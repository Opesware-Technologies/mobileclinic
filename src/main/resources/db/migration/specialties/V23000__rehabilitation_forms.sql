-- Pass 11a (D536-D537): module 33 rehabilitation and physiotherapy clinic forms (blueprint 2.25, rehab/physio forms; nutrition = module 34).
-- The blueprint names the forms but lists no fields: a record is the form type + notes + an answers JSON object validated for shape only.
-- No score, threshold or status is stored or computed. Clinical records are never deleted (no DELETE grant).
CREATE TABLE specialties.rehabilitation_form (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(120) NOT NULL,
    facility_id       varchar(64),
    patient_id        varchar(120) NOT NULL,
    form_type         varchar(60)  NOT NULL CHECK (form_type IN ('rom_muscle_strength_chart', 'functional_independence_measure', 'rehabilitation_progress',
                          'limb_measurement_casting', 'prosthetic_fitting_delivery_signoff', 'speech_language_assessment', 'occupational_therapy_assessment')),
    notes             text         CHECK (length(notes) <= 10000),
    answers           jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(answers) = 'object'),
    created_by_actor  varchar(120) NOT NULL,
    created_at        timestamptz  NOT NULL,
    updated_by_actor  varchar(120) NOT NULL,
    updated_at        timestamptz  NOT NULL,
    version           bigint       NOT NULL DEFAULT 1 CHECK (version >= 1),
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX rehabilitation_form_page_idx ON specialties.rehabilitation_form (tenant_id, created_at DESC, id DESC);
CREATE INDEX rehabilitation_form_patient_idx ON specialties.rehabilitation_form (tenant_id, patient_id, created_at DESC);
SELECT platform.enable_tenant_rls('specialties.rehabilitation_form');
GRANT SELECT, INSERT, UPDATE ON specialties.rehabilitation_form TO opes_app;
