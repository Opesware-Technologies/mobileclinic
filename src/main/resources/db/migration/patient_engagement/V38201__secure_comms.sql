-- Module 74 secure clinical communication (D1600-D1609). Clinic-entered on-call roster, group threads on the existing staff chat (messages stay in patient_engagement.chat_message
-- under channel_id 'thread:<id>'), and escalation records. NOTHING here sends anything externally: an escalation is a record of who was paged, when, and whether they acknowledged.
CREATE TABLE patient_engagement.oncall_entry (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    facility_id  varchar(64),
    role_label   varchar(120) NOT NULL CHECK (btrim(role_label) <> ''),
    staff_actor  varchar(120) NOT NULL CHECK (btrim(staff_actor) <> ''),
    staff_name   varchar(200) NOT NULL CHECK (btrim(staff_name) <> ''),
    contact_note varchar(300),
    starts_at    timestamptz  NOT NULL,
    ends_at      timestamptz  NOT NULL,
    recorded_by  varchar(120) NOT NULL,
    recorded_at  timestamptz  NOT NULL,
    retired_by   varchar(120),
    retired_at   timestamptz,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT oncall_window_ck CHECK (ends_at > starts_at),
    CONSTRAINT oncall_retire_ck CHECK ((retired_by IS NULL) = (retired_at IS NULL))
);
CREATE INDEX oncall_lookup_idx ON patient_engagement.oncall_entry (tenant_id, starts_at DESC, id);

CREATE TABLE patient_engagement.comm_thread (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    facility_id varchar(64),
    title       varchar(200) NOT NULL CHECK (btrim(title) <> ''),
    channel_id  varchar(130) NOT NULL,
    created_by  varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    closed_by   varchar(120),
    closed_at   timestamptz,
    version     integer      NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    UNIQUE (tenant_id, channel_id),
    CONSTRAINT comm_thread_close_ck CHECK ((closed_by IS NULL) = (closed_at IS NULL))
);
CREATE INDEX comm_thread_list_idx ON patient_engagement.comm_thread (tenant_id, created_at DESC, id DESC);

CREATE TABLE patient_engagement.comm_thread_member (
    tenant_id    varchar(64)  NOT NULL,
    thread_id    varchar(120) NOT NULL,
    actor_id     varchar(120) NOT NULL CHECK (btrim(actor_id) <> ''),
    display_name varchar(200) NOT NULL,
    added_at     timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, thread_id, actor_id),
    FOREIGN KEY (tenant_id, thread_id) REFERENCES patient_engagement.comm_thread (tenant_id, id)
);
CREATE INDEX comm_thread_member_actor_idx ON patient_engagement.comm_thread_member (tenant_id, actor_id, added_at DESC);

CREATE TABLE patient_engagement.escalation (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id             varchar(120) NOT NULL,
    facility_id    varchar(64),
    thread_id      varchar(120),
    oncall_entry_id varchar(120),
    escalated_from varchar(120),
    subject        varchar(300) NOT NULL CHECK (btrim(subject) <> ''),
    paged_actor    varchar(120) NOT NULL CHECK (btrim(paged_actor) <> ''),
    paged_name     varchar(200) NOT NULL,
    paged_by       varchar(120) NOT NULL,
    paged_at       timestamptz  NOT NULL,
    ack_by         varchar(120),
    ack_at         timestamptz,
    ack_note       varchar(300),
    version        integer      NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT escalation_ack_ck CHECK ((ack_by IS NULL) = (ack_at IS NULL))
);
CREATE INDEX escalation_list_idx ON patient_engagement.escalation (tenant_id, paged_at DESC, id DESC);
CREATE INDEX escalation_pending_idx ON patient_engagement.escalation (tenant_id, paged_actor, paged_at DESC) WHERE ack_at IS NULL;

SELECT platform.enable_tenant_rls('patient_engagement.oncall_entry');
SELECT platform.enable_tenant_rls('patient_engagement.comm_thread');
SELECT platform.enable_tenant_rls('patient_engagement.comm_thread_member');
SELECT platform.enable_tenant_rls('patient_engagement.escalation');
GRANT SELECT, INSERT, UPDATE ON patient_engagement.oncall_entry TO opes_app;   -- retire only (UPDATE); never deleted
GRANT SELECT, INSERT, UPDATE ON patient_engagement.comm_thread TO opes_app;    -- close only
GRANT SELECT, INSERT ON patient_engagement.comm_thread_member TO opes_app;
GRANT SELECT, INSERT, UPDATE ON patient_engagement.escalation TO opes_app;     -- acknowledge only
