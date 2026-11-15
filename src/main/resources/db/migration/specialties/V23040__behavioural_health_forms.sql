-- Pass 11a (D536-D537): Module 32 behavioural health and psychiatry (blueprint 2.21).
-- The blueprint names the forms but lists no fields: a record is the form type + notes + an answers JSON object validated for shape only.
-- CONFIDENTIAL (D539, HIV precedent D38): reads exclude platform staff; segregated psychotherapy notes are readable by clinicians only and are left out of lists for other roles. No rating-scale total (PHQ-9, GAD-7, MMSE) or risk level is computed (D537).
-- Clinical records are never deleted (no DELETE grant).
CREATE TABLE specialties.behavioural_health_form (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(120) NOT NULL,
    facility_id       varchar(64),
    patient_id        varchar(120) NOT NULL,
    form_type         varchar(60)  NOT NULL CHECK (form_type IN ('psychiatric_intake_evaluation', 'standardised_rating_scale', 'suicide_risk_assessment', 'group_therapy_attendance_note', 'segregated_psychotherapy_note', 'involuntary_admission_detention', 'mental_state_examination', 'safety_plan')),
    notes             text         CHECK (length(notes) <= 10000),
    answers           jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(answers) = 'object'),
    created_by_actor  varchar(120) NOT NULL,
    created_at        timestamptz  NOT NULL,
    updated_by_actor  varchar(120) NOT NULL,
    updated_at        timestamptz  NOT NULL,
    version           bigint       NOT NULL DEFAULT 1 CHECK (version >= 1),
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX behavioural_health_form_page_idx ON specialties.behavioural_health_form (tenant_id, created_at DESC, id DESC);
CREATE INDEX behavioural_health_form_patient_idx ON specialties.behavioural_health_form (tenant_id, patient_id, created_at DESC);
SELECT platform.enable_tenant_rls('specialties.behavioural_health_form');
GRANT SELECT, INSERT, UPDATE ON specialties.behavioural_health_form TO opes_app;
