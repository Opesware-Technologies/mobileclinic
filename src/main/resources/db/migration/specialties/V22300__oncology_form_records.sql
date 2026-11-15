-- Pass 11a (D529-D530): Module 28 oncology, chemotherapy & radiation oncology (blueprint 2.19 and the radiation-oncology forms of 2.14). The blueprint names these forms but no fields: each record stores the form code, notes and a
-- JSON-object answers payload (shape-checked only). No status machine (the blueprint states none), no clinical rule.

-- CLINICAL-RISK (D529): the regimen catalogue is clinic-configured and EMPTY; this migration seeds NO regimen, drug, dose, cycle or BSA formula.
-- An entry is a clinic-written name and description only. Entries are deactivated, never deleted (forms keep their reference).
CREATE TABLE specialties.oncology_regimen (
    tenant_id          varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120)  NOT NULL,
    name               varchar(200)  NOT NULL CHECK (btrim(name) <> ''),
    description        varchar(4000),
    active             boolean       NOT NULL DEFAULT true,
    created_by_actor   varchar(120)  NOT NULL,
    created_at         timestamptz   NOT NULL,
    updated_by_actor   varchar(120)  NOT NULL,
    updated_at         timestamptz   NOT NULL,
    version            bigint        NOT NULL DEFAULT 1 CHECK (version >= 1),
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX oncology_regimen_page_idx ON specialties.oncology_regimen (tenant_id, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('specialties.oncology_regimen');
GRANT SELECT, INSERT, UPDATE ON specialties.oncology_regimen TO opes_app;   -- configuration: deactivate, never delete

CREATE TABLE specialties.oncology_form_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120),
    form_type          varchar(60)  NOT NULL CHECK (form_type IN ('tnm_staging', 'tumour_board_case_summary', 'bsa_chemotherapy_dosing_administration', 'chemotherapy_toxicity_grading_ctcae', 'chemotherapy_spill_cleanup_checklist', 'radiation_therapy_dosimetry_plan', 'radiotherapy_daily_treatment_record')),
    notes              varchar(4000),
    answers            jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(answers) = 'object'),
    regimen_id         varchar(120),
    recorded_by_actor  varchar(120) NOT NULL,
    recorded_at        timestamptz  NOT NULL,
    updated_by_actor   varchar(120) NOT NULL,
    updated_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1 CHECK (version >= 1),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, regimen_id) REFERENCES specialties.oncology_regimen (tenant_id, id),
    CHECK ((patient_id IS NOT NULL) <> (form_type IN ('chemotherapy_spill_cleanup_checklist')))
);
CREATE INDEX oncology_form_page_idx ON specialties.oncology_form_record (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX oncology_form_patient_idx ON specialties.oncology_form_record (tenant_id, patient_id, recorded_at DESC);

SELECT platform.enable_tenant_rls('specialties.oncology_form_record');
GRANT SELECT, INSERT, UPDATE ON specialties.oncology_form_record TO opes_app;   -- clinical record: revisable (If-Match), never deleted

