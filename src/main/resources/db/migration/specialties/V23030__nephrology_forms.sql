-- Pass 11a (D536-D537): Module 29 nephrology, urology and dialysis (blueprint 2.18; transplant forms as plain records only).
-- The blueprint names the forms but lists no fields: a record is the form type + notes + an answers JSON object validated for shape only.
-- The water quality log is facility-level (no patient). No water-quality limit, dry-weight rule, machine setting or compatibility rule is computed (D537).
-- Clinical records are never deleted (no DELETE grant).
CREATE TABLE specialties.nephrology_form (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(120) NOT NULL,
    facility_id       varchar(64),
    patient_id        varchar(120),
    form_type         varchar(60)  NOT NULL CHECK (form_type IN ('dialysis_session_flow_sheet', 'vascular_access_log', 'dialysis_water_quality_log', 'uroflowmetry_post_void_residual', 'urinary_catheter_cauti_bundle', 'kidney_transplant_compatibility_checklist', 'post_transplant_follow_up')),
    notes             text         CHECK (length(notes) <= 10000),
    answers           jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(answers) = 'object'),
    created_by_actor  varchar(120) NOT NULL,
    created_at        timestamptz  NOT NULL,
    updated_by_actor  varchar(120) NOT NULL,
    updated_at        timestamptz  NOT NULL,
    version           bigint       NOT NULL DEFAULT 1 CHECK (version >= 1),
    PRIMARY KEY (tenant_id, id),
    CHECK ((form_type IN ('dialysis_water_quality_log')) = (patient_id IS NULL)),
    CHECK (patient_id IS NOT NULL OR facility_id IS NOT NULL)
);
CREATE INDEX nephrology_form_page_idx ON specialties.nephrology_form (tenant_id, created_at DESC, id DESC);
CREATE INDEX nephrology_form_patient_idx ON specialties.nephrology_form (tenant_id, patient_id, created_at DESC);
SELECT platform.enable_tenant_rls('specialties.nephrology_form');
GRANT SELECT, INSERT, UPDATE ON specialties.nephrology_form TO opes_app;
