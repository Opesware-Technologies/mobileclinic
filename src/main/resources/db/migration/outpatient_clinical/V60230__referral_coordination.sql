-- Module 7 extras on top of V40200: external physicians (tenant directory data), the referral event history (append-only), counter-referral notes (append-only,
-- receiving side only, after accept), the incoming-referral worklist (target facility/service) and clinic referral settings (versioned; every value NULL = unset
-- until the clinic sets it; no defaults are invented).

CREATE TABLE outpatient_clinical.external_physician (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id             varchar(120) NOT NULL,
    display_name   varchar(200) NOT NULL CHECK (btrim(display_name) <> ''),
    specialty      varchar(120),
    organization   varchar(200),
    license_number varchar(80),
    phone          varchar(60),
    email          varchar(200),
    active         boolean      NOT NULL DEFAULT true,
    version        bigint       NOT NULL,
    created_by     varchar(120) NOT NULL,
    created_at     timestamptz  NOT NULL,
    updated_by     varchar(120),
    updated_at     timestamptz,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX external_physician_list_idx ON outpatient_clinical.external_physician (tenant_id, display_name, id);
CREATE INDEX external_physician_tenant_created_idx ON outpatient_clinical.external_physician (tenant_id, created_at DESC, id DESC);

-- Receiving side of a referral: the facility (and optionally service) expected to handle it, and an optional external physician.
ALTER TABLE outpatient_clinical.referral ADD COLUMN target_facility_id varchar(64);
ALTER TABLE outpatient_clinical.referral ADD COLUMN target_service varchar(120);
ALTER TABLE outpatient_clinical.referral ADD COLUMN external_physician_id varchar(120);
ALTER TABLE outpatient_clinical.referral ADD CONSTRAINT referral_external_physician_fk FOREIGN KEY (tenant_id, external_physician_id) REFERENCES outpatient_clinical.external_physician (tenant_id, id);
CREATE INDEX referral_worklist_idx ON outpatient_clinical.referral (tenant_id, target_facility_id, created_at DESC, id DESC);
CREATE INDEX referral_tenant_created_idx ON outpatient_clinical.referral (tenant_id, created_at DESC, id DESC);

-- Event history: one row per state change, never updated or deleted.
CREATE TABLE outpatient_clinical.referral_event (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    referral_id varchar(120) NOT NULL,
    seq         integer      NOT NULL CHECK (seq >= 1),
    event_type  varchar(30)  NOT NULL CHECK (event_type IN ('requested', 'accepted', 'declined', 'cancelled', 'completed', 'counter_referral')),
    from_status varchar(10),
    to_status   varchar(10)  NOT NULL,
    reason      varchar(500),
    actor_id    varchar(120) NOT NULL,
    source      varchar(20)  NOT NULL DEFAULT 'api' CHECK (source IN ('api', 'backfill')),
    occurred_at timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    UNIQUE (tenant_id, referral_id, seq),
    FOREIGN KEY (tenant_id, referral_id) REFERENCES outpatient_clinical.referral (tenant_id, id)
);
CREATE INDEX referral_event_tenant_created_idx ON outpatient_clinical.referral_event (tenant_id, occurred_at DESC, id DESC);

-- Counter-referral: the receiving clinician's typed reply to the referrer.
CREATE TABLE outpatient_clinical.referral_counter_note (
    tenant_id   varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120)  NOT NULL,
    referral_id varchar(120)  NOT NULL,
    note_type   varchar(30)   NOT NULL CHECK (note_type IN ('consultation_findings', 'treatment_plan', 'follow_up_instructions', 'discharge_summary')),
    body        varchar(4000) NOT NULL CHECK (btrim(body) <> ''),
    author_id   varchar(120)  NOT NULL,
    facility_id varchar(64),
    created_at  timestamptz   NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, referral_id) REFERENCES outpatient_clinical.referral (tenant_id, id)
);
CREATE INDEX referral_counter_note_ref_idx ON outpatient_clinical.referral_counter_note (tenant_id, referral_id, created_at, id);
CREATE INDEX referral_counter_note_tenant_created_idx ON outpatient_clinical.referral_counter_note (tenant_id, created_at DESC, id DESC);

CREATE FUNCTION outpatient_clinical.referral_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% is append-only', TG_TABLE_NAME USING ERRCODE = '23514';
END $$;
CREATE TRIGGER referral_event_append_only BEFORE UPDATE OR DELETE ON outpatient_clinical.referral_event FOR EACH ROW EXECUTE FUNCTION outpatient_clinical.referral_append_only();
CREATE TRIGGER referral_counter_note_append_only BEFORE UPDATE OR DELETE ON outpatient_clinical.referral_counter_note FOR EACH ROW EXECUTE FUNCTION outpatient_clinical.referral_append_only();

-- Clinic referral settings: one row per tenant, all values NULL (unset) until the clinic sets them.
CREATE TABLE outpatient_clinical.referral_settings (
    tenant_id                  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    acceptance_target_hours    integer      CHECK (acceptance_target_hours BETWEEN 1 AND 8760),
    counter_referral_required  boolean,
    require_directory_entry    boolean,
    default_priority           varchar(10)  CHECK (default_priority IN ('routine', 'urgent', 'asap', 'stat')),
    version                    bigint       NOT NULL,
    updated_by                 varchar(120) NOT NULL,
    updated_at                 timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id)
);

-- Backfill the history for referrals created before this migration (the intermediate 'accepted' step of an already-closed referral is not recoverable).
INSERT INTO outpatient_clinical.referral_event (tenant_id, id, referral_id, seq, event_type, from_status, to_status, reason, actor_id, source, occurred_at)
SELECT tenant_id, 'bf-' || id || '-1', id, 1, 'requested', NULL, 'requested', NULL, requested_by, 'backfill', created_at FROM outpatient_clinical.referral;
INSERT INTO outpatient_clinical.referral_event (tenant_id, id, referral_id, seq, event_type, from_status, to_status, reason, actor_id, source, occurred_at)
SELECT tenant_id, 'bf-' || id || '-2', id, 2, workflow_status, NULL, workflow_status, decision_reason, coalesce(decided_by, requested_by), 'backfill', coalesce(decided_at, created_at)
FROM outpatient_clinical.referral WHERE workflow_status <> 'requested';

SELECT platform.enable_tenant_rls('outpatient_clinical.external_physician');
SELECT platform.enable_tenant_rls('outpatient_clinical.referral_event');
SELECT platform.enable_tenant_rls('outpatient_clinical.referral_counter_note');
SELECT platform.enable_tenant_rls('outpatient_clinical.referral_settings');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.external_physician TO opes_app;
GRANT SELECT, INSERT ON outpatient_clinical.referral_event TO opes_app;
GRANT SELECT, INSERT ON outpatient_clinical.referral_counter_note TO opes_app;
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.referral_settings TO opes_app;
