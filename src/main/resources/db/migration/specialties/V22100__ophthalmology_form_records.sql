-- Pass 11a (D527): Module 26 ophthalmology & optometry (blueprint 2.23, eye-care forms; flow: visual acuity -> refraction and IOP -> slit-lamp and imaging -> diagnosis -> spectacle prescription or surgery -> follow-up). The blueprint names these forms but no fields: each record stores the form code, notes and a
-- JSON-object answers payload (shape-checked only). No status machine (the blueprint states none), no clinical rule.

CREATE TABLE specialties.ophthalmology_form_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120),
    form_type          varchar(60)  NOT NULL CHECK (form_type IN ('visual_acuity_refraction', 'intraocular_pressure_log', 'slit_lamp_exam', 'eyeglass_contact_lens_prescription', 'cataract_surgery_biometry')),
    notes              varchar(4000),
    answers            jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(answers) = 'object'),
    regimen_id         varchar(120) CHECK (regimen_id IS NULL),
    recorded_by_actor  varchar(120) NOT NULL,
    recorded_at        timestamptz  NOT NULL,
    updated_by_actor   varchar(120) NOT NULL,
    updated_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1 CHECK (version >= 1),
    PRIMARY KEY (tenant_id, id),
    CHECK (patient_id IS NOT NULL)
);
CREATE INDEX ophthalmology_form_page_idx ON specialties.ophthalmology_form_record (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX ophthalmology_form_patient_idx ON specialties.ophthalmology_form_record (tenant_id, patient_id, recorded_at DESC);

SELECT platform.enable_tenant_rls('specialties.ophthalmology_form_record');
GRANT SELECT, INSERT, UPDATE ON specialties.ophthalmology_form_record TO opes_app;   -- clinical record: revisable (If-Match), never deleted

