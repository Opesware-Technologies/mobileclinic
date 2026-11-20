-- Clinical secure messaging (staff <-> staff), extending Module 74 secure comms (on-call roster + escalation records are reused, not duplicated).
-- Medical messaging, not chat: patient-contextual conversations (care team per patient/encounter), priority routine|urgent|stat with acknowledgement,
-- structured templates (SBAR, consult request, result notification, handover note, callback request), consult routing to the on-call of a department,
-- "save to chart" link-back, quoted in-app clinical items stored as TYPED REFERENCES ONLY (type, id, version, non-sensitive label) - content is never copied.
-- Retention / legal hold: nothing is ever hard-deleted. "Delete for me" is a per-member hide row; the message record stays. The app role has no DELETE grant.
-- All tables: tenant RLS forced (platform.enable_tenant_rls), opes_app NOBYPASSRLS.

CREATE TABLE patient_engagement.cm_conversation (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    facility_id   varchar(64),
    kind          varchar(20)  NOT NULL CHECK (kind IN ('direct', 'group', 'care_team', 'department', 'consult')),
    title         varchar(200) NOT NULL CHECK (btrim(title) <> ''),
    patient_id    varchar(120),                       -- patient context (pinned banner); never a name, the app reads the banner through its own RBAC
    encounter_id  varchar(120),
    department    varchar(120),                       -- department / specialty (matches an on-call role label) for department and consult conversations
    context_key   varchar(300),                       -- get-or-create key (care team per patient/encounter; direct pair)
    created_by    varchar(120) NOT NULL,
    created_at    timestamptz  NOT NULL,
    last_message_at timestamptz NOT NULL,
    version       integer      NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT cm_conversation_patient_ck CHECK (kind <> 'care_team' OR patient_id IS NOT NULL)
);
CREATE UNIQUE INDEX cm_conversation_context_uq ON patient_engagement.cm_conversation (tenant_id, context_key) WHERE context_key IS NOT NULL;
CREATE INDEX cm_conversation_recent_idx ON patient_engagement.cm_conversation (tenant_id, last_message_at DESC, id DESC);
CREATE INDEX cm_conversation_created_idx ON patient_engagement.cm_conversation (tenant_id, created_at DESC, id DESC);
CREATE INDEX cm_conversation_patient_idx ON patient_engagement.cm_conversation (tenant_id, patient_id, last_message_at DESC) WHERE patient_id IS NOT NULL;

CREATE TABLE patient_engagement.cm_member (
    tenant_id       varchar(64)  NOT NULL,
    conversation_id varchar(120) NOT NULL,
    actor_id        varchar(120) NOT NULL CHECK (btrim(actor_id) <> ''),
    display_name    varchar(200) NOT NULL,
    joined_at       timestamptz  NOT NULL,
    joined_reason   varchar(20)  NOT NULL CHECK (joined_reason IN ('creator', 'added', 'care_team', 'on_call', 'escalation', 'break_glass')),
    muted           boolean      NOT NULL DEFAULT false,
    history_from    timestamptz,                      -- NULL = sees the whole history; otherwise only messages sent at/after this instant (invited without history)
    PRIMARY KEY (tenant_id, conversation_id, actor_id),
    FOREIGN KEY (tenant_id, conversation_id) REFERENCES patient_engagement.cm_conversation (tenant_id, id)
);
CREATE INDEX cm_member_actor_idx ON patient_engagement.cm_member (tenant_id, actor_id);

CREATE TABLE patient_engagement.cm_message (
    tenant_id       varchar(64)   NOT NULL,
    id              varchar(120)  NOT NULL,
    conversation_id varchar(120)  NOT NULL,
    facility_id     varchar(64),
    seq             bigserial     NOT NULL,
    sender_actor    varchar(120)  NOT NULL,
    sender_name     varchar(200)  NOT NULL,
    kind            varchar(10)   NOT NULL DEFAULT 'user' CHECK (kind IN ('user', 'system')),
    body            varchar(4000),
    priority        varchar(10)   NOT NULL CHECK (priority IN ('routine', 'urgent', 'stat')),
    template        varchar(30)   CHECK (template IN ('sbar', 'consult_request', 'result_notification', 'handover_note', 'callback_request')),
    structured      jsonb,                                -- the template's fields (validated per template by the service)
    requires_ack    boolean       NOT NULL,
    sent_at         timestamptz   NOT NULL,
    escalate_at     timestamptz,                          -- null = no escalation (tenant setting null, routine, or acknowledged)
    escalated_at    timestamptz,
    escalation_id   varchar(120),                         -- patient_engagement.escalation record created by the sweep
    charted_note_id varchar(120),                         -- "save to chart": the progress note filed from this message
    charted_by      varchar(120),
    charted_at      timestamptz,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, conversation_id) REFERENCES patient_engagement.cm_conversation (tenant_id, id),
    CONSTRAINT cm_message_content_ck CHECK (kind = 'system' OR body IS NOT NULL OR structured IS NOT NULL),
    CONSTRAINT cm_message_chart_ck CHECK ((charted_note_id IS NULL) = (charted_at IS NULL))
);
CREATE INDEX cm_message_conv_idx ON patient_engagement.cm_message (tenant_id, conversation_id, seq DESC);
CREATE INDEX cm_message_escalate_idx ON patient_engagement.cm_message (tenant_id, escalate_at) WHERE escalate_at IS NOT NULL AND escalated_at IS NULL;

-- Quoted in-app items: a typed REFERENCE + a non-sensitive label (e.g. "Lab result"). Never content.
CREATE TABLE patient_engagement.cm_message_ref (
    tenant_id    varchar(64)  NOT NULL,
    message_id   varchar(120) NOT NULL,
    position     smallint     NOT NULL CHECK (position BETWEEN 0 AND 9),
    item_type    varchar(40)  NOT NULL,
    item_id      varchar(300) NOT NULL,
    item_version varchar(40),
    label        varchar(80)  NOT NULL,
    PRIMARY KEY (tenant_id, message_id, position),
    FOREIGN KEY (tenant_id, message_id) REFERENCES patient_engagement.cm_message (tenant_id, id)
);

-- Read receipt + acknowledgement per recipient (insert once; ack_at set once).
CREATE TABLE patient_engagement.cm_receipt (
    tenant_id  varchar(64)  NOT NULL,
    message_id varchar(120) NOT NULL,
    actor_id   varchar(120) NOT NULL,
    read_at    timestamptz  NOT NULL,
    ack_at     timestamptz,
    ack_name   varchar(200),
    PRIMARY KEY (tenant_id, message_id, actor_id),
    FOREIGN KEY (tenant_id, message_id) REFERENCES patient_engagement.cm_message (tenant_id, id)
);

-- "Delete for me": hides the message for one member only. The message record is retained (legal hold / retention policy).
CREATE TABLE patient_engagement.cm_hidden (
    tenant_id  varchar(64)  NOT NULL,
    message_id varchar(120) NOT NULL,
    actor_id   varchar(120) NOT NULL,
    hidden_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, message_id, actor_id),
    FOREIGN KEY (tenant_id, message_id) REFERENCES patient_engagement.cm_message (tenant_id, id)
);

-- Emergency ("break-glass") access to a patient's care-team conversation by staff who are neither a member nor invited: a mandatory stated purpose,
-- audited, announced in the conversation and pushed to every existing member (the alert). Append-only (no UPDATE/DELETE path in the app).
CREATE TABLE patient_engagement.cm_break_glass (
    tenant_id       varchar(64)  NOT NULL,
    id              varchar(120) NOT NULL,
    conversation_id varchar(120) NOT NULL,
    facility_id     varchar(64),
    patient_id      varchar(120) NOT NULL,
    actor_id        varchar(120) NOT NULL,
    actor_roles     varchar(300) NOT NULL,
    purpose         varchar(500) NOT NULL CHECK (char_length(btrim(purpose)) >= 10),
    accessed_at     timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, conversation_id) REFERENCES patient_engagement.cm_conversation (tenant_id, id)
);
CREATE INDEX cm_break_glass_recent_idx ON patient_engagement.cm_break_glass (tenant_id, accessed_at DESC, id DESC);
CREATE INDEX cm_break_glass_patient_idx ON patient_engagement.cm_break_glass (tenant_id, patient_id, accessed_at DESC);

-- Tenant-configured escalation interval for unacknowledged urgent / STAT messages. NULL = no escalation (default: nothing is assumed).
CREATE TABLE patient_engagement.cm_settings (
    tenant_id               varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    urgent_escalate_minutes integer CHECK (urgent_escalate_minutes BETWEEN 1 AND 1440),
    stat_escalate_minutes   integer CHECK (stat_escalate_minutes BETWEEN 1 AND 1440),
    updated_by              varchar(120) NOT NULL,
    updated_at              timestamptz  NOT NULL,
    version                 integer      NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id)
);

-- Patient portal channel (stays separate from staff messaging): quoted references + clinician triage of patient messages.
CREATE TABLE patient_engagement.portal_message_ref (
    tenant_id    varchar(64)  NOT NULL,
    message_id   varchar(120) NOT NULL,
    position     smallint     NOT NULL CHECK (position BETWEEN 0 AND 9),
    item_type    varchar(40)  NOT NULL,
    item_id      varchar(300) NOT NULL,
    item_version varchar(40),
    label        varchar(80)  NOT NULL,
    PRIMARY KEY (tenant_id, message_id, position),
    FOREIGN KEY (tenant_id, message_id) REFERENCES patient_engagement.portal_message (tenant_id, id)
);

CREATE TABLE patient_engagement.portal_message_triage (
    tenant_id      varchar(64)  NOT NULL,
    message_id     varchar(120) NOT NULL,
    status         varchar(20)  NOT NULL CHECK (status IN ('new', 'in_review', 'actioned', 'closed')),
    priority       varchar(10)  NOT NULL CHECK (priority IN ('routine', 'urgent', 'stat')),
    assigned_actor varchar(120),
    note           varchar(300),
    triaged_by     varchar(120) NOT NULL,
    triaged_at     timestamptz  NOT NULL,
    version        integer      NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, message_id),
    FOREIGN KEY (tenant_id, message_id) REFERENCES patient_engagement.portal_message (tenant_id, id)
);

SELECT platform.enable_tenant_rls('patient_engagement.cm_conversation');
SELECT platform.enable_tenant_rls('patient_engagement.cm_member');
SELECT platform.enable_tenant_rls('patient_engagement.cm_message');
SELECT platform.enable_tenant_rls('patient_engagement.cm_message_ref');
SELECT platform.enable_tenant_rls('patient_engagement.cm_receipt');
SELECT platform.enable_tenant_rls('patient_engagement.cm_hidden');
SELECT platform.enable_tenant_rls('patient_engagement.cm_break_glass');
SELECT platform.enable_tenant_rls('patient_engagement.cm_settings');
SELECT platform.enable_tenant_rls('patient_engagement.portal_message_ref');
SELECT platform.enable_tenant_rls('patient_engagement.portal_message_triage');

-- No DELETE anywhere (retention / legal hold). UPDATEs are column-limited.
GRANT SELECT, INSERT ON patient_engagement.cm_conversation TO opes_app;
GRANT UPDATE (last_message_at, version) ON patient_engagement.cm_conversation TO opes_app;
GRANT SELECT, INSERT ON patient_engagement.cm_member TO opes_app;
GRANT UPDATE (muted) ON patient_engagement.cm_member TO opes_app;
GRANT SELECT, INSERT ON patient_engagement.cm_message TO opes_app;
GRANT UPDATE (escalate_at, escalated_at, escalation_id, charted_note_id, charted_by, charted_at) ON patient_engagement.cm_message TO opes_app;
GRANT USAGE ON SEQUENCE patient_engagement.cm_message_seq_seq TO opes_app;
GRANT SELECT, INSERT ON patient_engagement.cm_message_ref TO opes_app;
GRANT SELECT, INSERT ON patient_engagement.cm_receipt TO opes_app;
GRANT UPDATE (ack_at, ack_name) ON patient_engagement.cm_receipt TO opes_app;
GRANT SELECT, INSERT ON patient_engagement.cm_hidden TO opes_app;
GRANT SELECT, INSERT ON patient_engagement.cm_break_glass TO opes_app;
GRANT SELECT, INSERT, UPDATE ON patient_engagement.cm_settings TO opes_app;
GRANT SELECT, INSERT ON patient_engagement.portal_message_ref TO opes_app;
GRANT SELECT, INSERT, UPDATE ON patient_engagement.portal_message_triage TO opes_app;
