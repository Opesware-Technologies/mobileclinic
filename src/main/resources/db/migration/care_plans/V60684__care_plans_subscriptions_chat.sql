-- Patient subscriptions (manual renewal with reminders, no auto-debit: D5/D6), the Health Chat link (portal thread scoped to an enrolment) and the append-only
-- disclosure log of every record a patient shares in a Health Chat. The disclosure columns mirror patient_engagement.chat_disclosure (feat/audit-trail, staff
-- chat), which is not on main yet; once it lands the two can be unified (see the module README note in CarePlanService).
CREATE TABLE care_plans.subscription (
    tenant_id      varchar(64)   NOT NULL,
    id             varchar(120)  NOT NULL,
    enrolment_id   varchar(120)  NOT NULL,
    offering_id    varchar(120)  NOT NULL,
    facility_id    varchar(64)   NOT NULL,
    patient_id     varchar(120)  NOT NULL,
    status         varchar(16)   NOT NULL CHECK (status IN ('pending_payment', 'active', 'past_due', 'cancelled')),
    amount_xaf     bigint        CHECK (amount_xaf IS NULL OR amount_xaf >= 0),
    billing_period varchar(12),
    period_start   date,
    period_end     date,
    invoice_id     varchar(120),
    paid_invoice_id varchar(120),
    collection_id  varchar(120),
    reminded_at    timestamptz,
    cancelled_at   timestamptz,
    created_at     timestamptz   NOT NULL DEFAULT now(),
    updated_at     timestamptz   NOT NULL DEFAULT now(),
    version        bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, enrolment_id) REFERENCES care_plans.enrolment (tenant_id, id),
    FOREIGN KEY (tenant_id, offering_id) REFERENCES care_plans.offering (tenant_id, id)
);
CREATE INDEX subscription_patient_idx ON care_plans.subscription (tenant_id, patient_id, created_at DESC);
CREATE INDEX subscription_list_idx ON care_plans.subscription (tenant_id, facility_id, status, created_at DESC, id DESC);
CREATE UNIQUE INDEX subscription_enrolment_open_uq ON care_plans.subscription (tenant_id, enrolment_id) WHERE status <> 'cancelled';

CREATE TABLE care_plans.chat_link (
    tenant_id     varchar(64)   NOT NULL,
    enrolment_id  varchar(120)  NOT NULL,
    opened_by     varchar(120)  NOT NULL,
    opened_at     timestamptz   NOT NULL,
    closed_at     timestamptz,
    PRIMARY KEY (tenant_id, enrolment_id),
    FOREIGN KEY (tenant_id, enrolment_id) REFERENCES care_plans.enrolment (tenant_id, id)
);

CREATE TABLE care_plans.chat_disclosure (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                uuid         NOT NULL,
    facility_id       varchar(64)  NOT NULL,
    conversation_id   varchar(120) NOT NULL,            -- the enrolment id (the Health Chat thread)
    message_id        varchar(120) NOT NULL,            -- patient_engagement.portal_message id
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
    CONSTRAINT cp_chat_disclosure_resolution_ck CHECK ((resolution_status = 'open') = (resolved_at IS NULL) AND (resolved_at IS NULL) = (resolved_by IS NULL))
);
CREATE UNIQUE INDEX cp_chat_disclosure_uq ON care_plans.chat_disclosure (tenant_id, message_id, recipient_actor, item_type, coalesce(item_id, ''));
CREATE INDEX cp_chat_disclosure_time_idx ON care_plans.chat_disclosure (tenant_id, shared_at DESC, id DESC);
CREATE INDEX cp_chat_disclosure_patient_idx ON care_plans.chat_disclosure (tenant_id, patient_id, shared_at DESC);

CREATE FUNCTION care_plans.chat_disclosure_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'UPDATE' THEN
        RAISE EXCEPTION 'care_plans.chat_disclosure is append-only' USING ERRCODE = 'insufficient_privilege';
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
    RETURN NEW;
END $$;
CREATE TRIGGER cp_chat_disclosure_guard BEFORE UPDATE OR DELETE ON care_plans.chat_disclosure FOR EACH ROW EXECUTE FUNCTION care_plans.chat_disclosure_guard();

SELECT platform.enable_tenant_rls('care_plans.subscription');
SELECT platform.enable_tenant_rls('care_plans.chat_link');
SELECT platform.enable_tenant_rls('care_plans.chat_disclosure');
GRANT SELECT, INSERT, UPDATE ON care_plans.subscription TO opes_app;
GRANT SELECT, INSERT, UPDATE ON care_plans.chat_link TO opes_app;
GRANT SELECT, INSERT ON care_plans.chat_disclosure TO opes_app;
GRANT UPDATE (delivered_at, first_viewed_at, acknowledged_at) ON care_plans.chat_disclosure TO opes_app;
