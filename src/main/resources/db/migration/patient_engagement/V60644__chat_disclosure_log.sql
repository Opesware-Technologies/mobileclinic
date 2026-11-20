-- Health Chat disclosure log (feat/audit-trail, owner requirement 2026-11-20). Health Chats exist so staff share patient data INSIDE the app, within one facility,
-- and every share is logged: one row per recipient per shared item (or per "conversation_context" when a patient care-team chat carries no quoted item).
-- Rows hold ids, codes and times only; purpose_text is the sender's optional free text (never copied into the audit hash chain, which records only its length
-- and SHA-256). Append-only: opes_app has SELECT + INSERT and a column-level UPDATE on the lifecycle columns only; the guard trigger lets a lifecycle time be
-- set once (null -> value) and the resolution move once from 'open'; every other change, DELETE and TRUNCATE is refused. Resolution goes through the
-- dedicated function patient_engagement.chat_disclosure_resolve (SECURITY INVOKER: tenant RLS still applies).

CREATE TABLE patient_engagement.chat_disclosure (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                uuid         NOT NULL,
    facility_id       varchar(64)  NOT NULL,
    conversation_id   varchar(120) NOT NULL,
    message_id        varchar(120) NOT NULL,
    discloser_actor   varchar(120) NOT NULL CHECK (btrim(discloser_actor) <> ''),
    discloser_role    varchar(200) NOT NULL,
    recipient_actor   varchar(120) NOT NULL CHECK (btrim(recipient_actor) <> ''),
    recipient_role    varchar(120),
    patient_id        varchar(120) NOT NULL,
    item_type         varchar(40)  NOT NULL CHECK (item_type ~ '^[a-z_]{2,40}$'),
    item_id           varchar(300),
    purpose_code      varchar(40)  NOT NULL CHECK (purpose_code ~ '^[a-z_]{2,40}$'),
    purpose_text      varchar(500),
    shared_at         timestamptz  NOT NULL,
    delivered_at      timestamptz,
    first_viewed_at   timestamptz,
    acknowledged_at   timestamptz,
    resolution_status varchar(12)  NOT NULL DEFAULT 'open' CHECK (resolution_status IN ('open', 'resolved', 'not_needed')),
    resolved_at       timestamptz,
    resolved_by       varchar(120),
    resolution_note   varchar(500),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, message_id) REFERENCES patient_engagement.cm_message (tenant_id, id),
    CONSTRAINT chat_disclosure_item_ck CHECK ((item_type = 'conversation_context') = (item_id IS NULL)),
    CONSTRAINT chat_disclosure_resolution_ck CHECK ((resolution_status = 'open') = (resolved_at IS NULL) AND (resolved_at IS NULL) = (resolved_by IS NULL))
);
CREATE UNIQUE INDEX chat_disclosure_uq ON patient_engagement.chat_disclosure (tenant_id, message_id, recipient_actor, item_type, coalesce(item_id, ''));
CREATE INDEX chat_disclosure_time_idx ON patient_engagement.chat_disclosure (tenant_id, shared_at DESC, id DESC);
CREATE INDEX chat_disclosure_patient_idx ON patient_engagement.chat_disclosure (tenant_id, patient_id, shared_at DESC);
CREATE INDEX chat_disclosure_discloser_idx ON patient_engagement.chat_disclosure (tenant_id, discloser_actor, shared_at DESC);
CREATE INDEX chat_disclosure_recipient_idx ON patient_engagement.chat_disclosure (tenant_id, recipient_actor, shared_at DESC);
CREATE INDEX chat_disclosure_message_idx ON patient_engagement.chat_disclosure (tenant_id, message_id);

CREATE FUNCTION patient_engagement.chat_disclosure_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'UPDATE' THEN
        RAISE EXCEPTION 'patient_engagement.chat_disclosure is append-only' USING ERRCODE = 'insufficient_privilege';
    END IF;
    IF (NEW.tenant_id, NEW.id, NEW.facility_id, NEW.conversation_id, NEW.message_id, NEW.discloser_actor, NEW.discloser_role, NEW.recipient_actor, NEW.recipient_role,
        NEW.patient_id, NEW.item_type, NEW.item_id, NEW.purpose_code, NEW.purpose_text, NEW.shared_at)
       IS DISTINCT FROM
       (OLD.tenant_id, OLD.id, OLD.facility_id, OLD.conversation_id, OLD.message_id, OLD.discloser_actor, OLD.discloser_role, OLD.recipient_actor, OLD.recipient_role,
        OLD.patient_id, OLD.item_type, OLD.item_id, OLD.purpose_code, OLD.purpose_text, OLD.shared_at) THEN
        RAISE EXCEPTION 'a disclosure record cannot be changed' USING ERRCODE = 'insufficient_privilege';
    END IF;
    IF (OLD.delivered_at IS NOT NULL AND NEW.delivered_at IS DISTINCT FROM OLD.delivered_at)
       OR (OLD.first_viewed_at IS NOT NULL AND NEW.first_viewed_at IS DISTINCT FROM OLD.first_viewed_at)
       OR (OLD.acknowledged_at IS NOT NULL AND NEW.acknowledged_at IS DISTINCT FROM OLD.acknowledged_at) THEN
        RAISE EXCEPTION 'a disclosure lifecycle time is set once' USING ERRCODE = 'insufficient_privilege';
    END IF;
    IF OLD.resolution_status <> 'open' AND (NEW.resolution_status, NEW.resolved_at, NEW.resolved_by, NEW.resolution_note)
       IS DISTINCT FROM (OLD.resolution_status, OLD.resolved_at, OLD.resolved_by, OLD.resolution_note) THEN
        RAISE EXCEPTION 'a disclosure is resolved once' USING ERRCODE = 'insufficient_privilege';
    END IF;
    IF OLD.resolution_status = 'open' AND NEW.resolution_status = 'open' AND NEW.resolution_note IS DISTINCT FROM OLD.resolution_note THEN
        RAISE EXCEPTION 'a resolution note needs a resolution' USING ERRCODE = 'insufficient_privilege';
    END IF;
    RETURN NEW;
END
$$;
CREATE TRIGGER chat_disclosure_guard_ud BEFORE UPDATE OR DELETE ON patient_engagement.chat_disclosure FOR EACH ROW EXECUTE FUNCTION patient_engagement.chat_disclosure_guard();
CREATE TRIGGER chat_disclosure_guard_t BEFORE TRUNCATE ON patient_engagement.chat_disclosure FOR EACH STATEMENT EXECUTE FUNCTION patient_engagement.chat_disclosure_guard();

-- Dedicated resolution function: open rows of one message (optionally of one recipient) become resolved / not_needed. Returns the number of rows changed.
CREATE FUNCTION patient_engagement.chat_disclosure_resolve(p_tenant text, p_message text, p_recipient text, p_status text, p_by text, p_note text, p_at timestamptz)
    RETURNS integer LANGUAGE plpgsql SECURITY INVOKER SET search_path = pg_catalog, patient_engagement AS $$
DECLARE n integer;
BEGIN
    IF p_status NOT IN ('resolved', 'not_needed') THEN RAISE EXCEPTION 'invalid resolution status' USING ERRCODE = '22023'; END IF;
    UPDATE patient_engagement.chat_disclosure SET resolution_status = p_status, resolved_at = p_at, resolved_by = p_by, resolution_note = p_note
     WHERE tenant_id = p_tenant AND message_id = p_message AND resolution_status = 'open' AND (p_recipient IS NULL OR recipient_actor = p_recipient);
    GET DIAGNOSTICS n = ROW_COUNT;
    RETURN n;
END
$$;
REVOKE ALL ON FUNCTION patient_engagement.chat_disclosure_resolve(text, text, text, text, text, text, timestamptz) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION patient_engagement.chat_disclosure_resolve(text, text, text, text, text, text, timestamptz) TO opes_app;

-- Tenant-configurable purpose list (no rows = the built-in list in ClinicalMessagingService.DEFAULT_PURPOSES).
CREATE TABLE patient_engagement.cm_disclosure_purpose (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    code          varchar(40)  NOT NULL CHECK (code ~ '^[a-z_]{2,40}$'),
    label         varchar(120) NOT NULL CHECK (btrim(label) <> ''),
    requires_text boolean      NOT NULL DEFAULT false,
    active        boolean      NOT NULL DEFAULT true,
    position      integer      NOT NULL CHECK (position >= 0),
    PRIMARY KEY (tenant_id, code)
);
CREATE TABLE patient_engagement.cm_disclosure_purpose_set (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    version    integer      NOT NULL CHECK (version >= 1),
    updated_by varchar(120) NOT NULL,
    updated_at timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id)
);

-- Read position of the worklist-completion consumer (outbox event outpatient_clinical.clinician_inbox_task.completed, source chat_message).
CREATE TABLE patient_engagement.cm_disclosure_event_cursor (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    last_at    timestamptz  NOT NULL,
    last_id    varchar(120) NOT NULL,
    updated_at timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id)
);

SELECT platform.enable_tenant_rls('patient_engagement.chat_disclosure');
SELECT platform.enable_tenant_rls('patient_engagement.cm_disclosure_purpose');
SELECT platform.enable_tenant_rls('patient_engagement.cm_disclosure_purpose_set');
SELECT platform.enable_tenant_rls('patient_engagement.cm_disclosure_event_cursor');
GRANT SELECT, INSERT ON patient_engagement.chat_disclosure TO opes_app;
GRANT UPDATE (delivered_at, first_viewed_at, acknowledged_at, resolution_status, resolved_at, resolved_by, resolution_note) ON patient_engagement.chat_disclosure TO opes_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON patient_engagement.cm_disclosure_purpose TO opes_app;
GRANT SELECT, INSERT, UPDATE ON patient_engagement.cm_disclosure_purpose_set TO opes_app;
GRANT SELECT, INSERT, UPDATE ON patient_engagement.cm_disclosure_event_cursor TO opes_app;
