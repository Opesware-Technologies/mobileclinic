-- Pass 11a (D515): Blood Bank & Transfusion records (module 17) - blueprint 2.13.
-- Generic records: the blueprint lists form names but no fields, so answers are a JSON object checked for shape only. No clinical values are seeded.

CREATE TABLE diagnostics.blood_bank_form_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120),
    linked_patient_id  varchar(120) CHECK (linked_patient_id IS NULL),
    kind               varchar(60)  NOT NULL CHECK (kind IN ('donor_health_screening', 'donor_deferral_notice', 'group_crossmatch_slip', 'cold_chain_issue_voucher', 'transfusion_reaction_investigation', 'unit_discard_log')),
    reference          varchar(120),
    status             varchar(40) CHECK (status IS NULL),
    outcome            varchar(40) CHECK (outcome IS NULL),
    outcome_at         timestamptz,
    answers            jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(answers) = 'object'),
    notes              varchar(4000),
    recorded_by_actor  varchar(120) NOT NULL,
    recorded_at        timestamptz  NOT NULL,
    updated_by_actor   varchar(120) NOT NULL,
    updated_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX blood_bank_form_record_page_idx ON diagnostics.blood_bank_form_record (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX blood_bank_form_record_patient_idx ON diagnostics.blood_bank_form_record (tenant_id, patient_id, recorded_at DESC);
SELECT platform.enable_tenant_rls('diagnostics.blood_bank_form_record');
GRANT SELECT, INSERT, UPDATE ON diagnostics.blood_bank_form_record TO opes_app;   -- clinical records are never deleted

CREATE TABLE diagnostics.blood_unit (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120),
    linked_patient_id  varchar(120) CHECK (linked_patient_id IS NULL),
    kind               varchar(60)  NOT NULL CHECK (kind IN ('blood_unit')),
    reference          varchar(120) NOT NULL,
    status             varchar(40) CHECK (status IS NULL),
    outcome            varchar(40) CHECK (outcome IS NULL),
    outcome_at         timestamptz,
    answers            jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(answers) = 'object'),
    notes              varchar(4000),
    recorded_by_actor  varchar(120) NOT NULL,
    recorded_at        timestamptz  NOT NULL,
    updated_by_actor   varchar(120) NOT NULL,
    updated_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX blood_unit_page_idx ON diagnostics.blood_unit (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX blood_unit_patient_idx ON diagnostics.blood_unit (tenant_id, patient_id, recorded_at DESC);
CREATE UNIQUE INDEX blood_unit_reference_uq ON diagnostics.blood_unit (tenant_id, reference);
SELECT platform.enable_tenant_rls('diagnostics.blood_unit');
GRANT SELECT, INSERT, UPDATE ON diagnostics.blood_unit TO opes_app;   -- clinical records are never deleted

