-- Pass 11a (D536-D537): Module 31 neurology, sleep medicine and genetics (blueprint 2.20).
-- The blueprint names the forms but lists no fields: a record is the form type + notes + an answers JSON object validated for shape only.
-- No scale total (Epworth, ISI, NIHSS) is computed: item answers are stored as entered (D537).
-- Clinical records are never deleted (no DELETE grant).
CREATE TABLE specialties.neurology_form (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(120) NOT NULL,
    facility_id       varchar(64),
    patient_id        varchar(120) NOT NULL,
    form_type         varchar(60)  NOT NULL CHECK (form_type IN ('eeg_interpretation', 'emg_nerve_conduction', 'polysomnography_cpap_titration', 'epworth_sleepiness_scale', 'insomnia_severity_index', 'nihss', 'seizure_chart', 'family_pedigree_chart', 'genetic_counselling_wgs_consent')),
    notes             text         CHECK (length(notes) <= 10000),
    answers           jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(answers) = 'object'),
    created_by_actor  varchar(120) NOT NULL,
    created_at        timestamptz  NOT NULL,
    updated_by_actor  varchar(120) NOT NULL,
    updated_at        timestamptz  NOT NULL,
    version           bigint       NOT NULL DEFAULT 1 CHECK (version >= 1),
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX neurology_form_page_idx ON specialties.neurology_form (tenant_id, created_at DESC, id DESC);
CREATE INDEX neurology_form_patient_idx ON specialties.neurology_form (tenant_id, patient_id, created_at DESC);
SELECT platform.enable_tenant_rls('specialties.neurology_form');
GRANT SELECT, INSERT, UPDATE ON specialties.neurology_form TO opes_app;
