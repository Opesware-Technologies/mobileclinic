-- Module 19 (BUILDING, G1): generic clinical records. The blueprint lists the forms but no fields: answers are a JSON object checked for shape only. No clinical rule, score or threshold is stored or computed.
-- Records are never deleted (SELECT, INSERT, UPDATE only); updates need the record version (If-Match).
CREATE TABLE inpatient_acute.nursing_form_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120) NOT NULL,
    linked_patient_id  varchar(120),
    kind               varchar(60)  NOT NULL CHECK (kind IN ('inpatient_admission_assessment', 'nursing_care_plan', 'sbar_handover', 'intake_output_chart', 'blood_glucose_insulin_chart', 'iv_infusion_cannula_chart', 'patient_education_record', 'discharge_planning_checklist', 'inpatient_discharge_summary', 'braden_scale', 'morse_fall_risk', 'neuro_observation_gcs', 'pain_assessment', 'vte_risk_assessment', 'pressure_injury_wound', 'medication_administration_record', 'controlled_substance_count_log', 'high_alert_double_check', 'blood_transfusion_monitoring')),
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
CREATE INDEX nursing_form_record_page_idx ON inpatient_acute.nursing_form_record (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX nursing_form_record_patient_idx ON inpatient_acute.nursing_form_record (tenant_id, patient_id, recorded_at DESC);
SELECT platform.enable_tenant_rls('inpatient_acute.nursing_form_record');
GRANT SELECT, INSERT, UPDATE ON inpatient_acute.nursing_form_record TO opes_app;
