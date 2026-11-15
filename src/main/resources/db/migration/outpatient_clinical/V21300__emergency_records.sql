-- Pass 11a (D517): Emergency Department records (module 20) - blueprint 2.4 (ED parts) and section 13.2.
-- Generic records: the blueprint lists form names but no fields, so answers are a JSON object checked for shape only. No clinical values are seeded.

CREATE TABLE outpatient_clinical.emergency_form_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120) NOT NULL,
    linked_patient_id  varchar(120) CHECK (linked_patient_id IS NULL),
    kind               varchar(60)  NOT NULL CHECK (kind IN ('trauma_resuscitation_flow_sheet', 'sepsis_screening', 'code_blue_cpr_record', 'rapid_response_call', 'restraint_seclusion_log', 'elopement_risk_incident', 'mci_triage_tag', 'ambulance_handover')),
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
CREATE INDEX emergency_form_record_page_idx ON outpatient_clinical.emergency_form_record (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX emergency_form_record_patient_idx ON outpatient_clinical.emergency_form_record (tenant_id, patient_id, recorded_at DESC);
SELECT platform.enable_tenant_rls('outpatient_clinical.emergency_form_record');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.emergency_form_record TO opes_app;   -- clinical records are never deleted

CREATE TABLE outpatient_clinical.emergency_visit (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120) NOT NULL,
    linked_patient_id  varchar(120) CHECK (linked_patient_id IS NULL),
    kind               varchar(60)  NOT NULL CHECK (kind IN ('emergency_visit')),
    reference          varchar(120),
    status             varchar(40) NOT NULL CHECK (status IN ('arrival', 'triage', 'bay', 'treatment', 'disposition')),
    outcome            varchar(40) CHECK (outcome IS NULL OR outcome IN ('discharge', 'admit', 'theatre', 'transfer', 'death')),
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
CREATE INDEX emergency_visit_page_idx ON outpatient_clinical.emergency_visit (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX emergency_visit_patient_idx ON outpatient_clinical.emergency_visit (tenant_id, patient_id, recorded_at DESC);
SELECT platform.enable_tenant_rls('outpatient_clinical.emergency_visit');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.emergency_visit TO opes_app;   -- clinical records are never deleted

