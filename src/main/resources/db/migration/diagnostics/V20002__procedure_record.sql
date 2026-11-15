-- Pass 11a (module 15 Procedure & Functional Diagnostics, D502). Generic form-register table (D500): typed common columns, form body in a shape-checked jsonb object.
-- The blueprint lists form names only (no fields); stages are copied verbatim from blueprint Part 13. No clinical rule, value or threshold.
CREATE TABLE diagnostics.procedure_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120),
    form_type          varchar(80)  NOT NULL CHECK (form_type IN ('ecg_holter_interpretation', 'echocardiogram_stress_test_report', 'spirometry_pft_report', 'cardiac_catheterisation_report', 'endoscopy_colonoscopy_procedure_sedation_record', 'bowel_preparation_instructions_consent', 'liver_biopsy_paracentesis_procedure_note', 'endoscope_reprocessing_log')),
    form_version       varchar(64),
    stage              varchar(40)  NOT NULL CHECK (stage IN ('ordered', 'test_on_device', 'data_imported', 'interpreted', 'report_signed')),
    answers            jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(answers) = 'object'),
    notes              text         CHECK (length(notes) <= 8000),
    signatories        jsonb        NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(signatories) = 'array'),
    signed_by_actor    varchar(120),
    signed_at          timestamptz,
    withdrawn_by_actor varchar(120),
    withdrawn_at       timestamptz,
    created_by_actor   varchar(120) NOT NULL,
    created_at         timestamptz  NOT NULL,
    updated_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK (patient_id IS NOT NULL OR form_type = 'endoscope_reprocessing_log'),
    CHECK ((signed_by_actor IS NULL) = (signed_at IS NULL)),
    CHECK ((withdrawn_by_actor IS NULL) = (withdrawn_at IS NULL)),
    CHECK (withdrawn_at IS NULL OR signed_at IS NOT NULL)
);
CREATE INDEX procedure_record_page_idx ON diagnostics.procedure_record (tenant_id, created_at DESC, id DESC);
CREATE INDEX procedure_record_patient_idx ON diagnostics.procedure_record (tenant_id, patient_id, created_at DESC);

SELECT platform.enable_tenant_rls('diagnostics.procedure_record');
GRANT SELECT, INSERT, UPDATE ON diagnostics.procedure_record TO opes_app;   -- clinical records are never deleted
