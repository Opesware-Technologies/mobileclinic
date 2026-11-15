-- Pass 11a (D514): Paediatrics, Neonatology & NICU records (module 24) - blueprint 2.9 and the NICU part of 2.6.
-- Generic records: the blueprint lists form names but no fields, so answers are a JSON object checked for shape only. No clinical values are seeded.

CREATE TABLE inpatient_acute.neonatal_form_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120) NOT NULL,
    linked_patient_id  varchar(120),
    kind               varchar(60)  NOT NULL CHECK (kind IN ('newborn_assessment_apgar', 'birth_notification', 'live_birth_certificate', 'newborn_discharge_exam', 'immunisation_record', 'growth_curve', 'developmental_milestones', 'imci_sick_child', 'perinatal_death_notification', 'nicu_flow_sheet', 'phototherapy_bilirubin_chart', 'kangaroo_mother_care_log', 'neonatal_feeding_chart')),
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
CREATE INDEX neonatal_form_record_page_idx ON inpatient_acute.neonatal_form_record (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX neonatal_form_record_patient_idx ON inpatient_acute.neonatal_form_record (tenant_id, patient_id, recorded_at DESC);
SELECT platform.enable_tenant_rls('inpatient_acute.neonatal_form_record');
GRANT SELECT, INSERT, UPDATE ON inpatient_acute.neonatal_form_record TO opes_app;   -- clinical records are never deleted

