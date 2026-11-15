-- Pass 11a (D526): module 27 ENT & audiology. Blueprint 2.23 names three ENT forms but no fields: each record stores the form code, notes and a
-- JSON-object answers payload (shape-checked only). No status machine (the blueprint states none), no clinical rule. regimen_id stays NULL (oncology only).

CREATE TABLE specialties.ent_form_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120),
    form_type          varchar(60)  NOT NULL CHECK (form_type IN ('pure_tone_audiogram_tympanometry', 'nasal_endoscopy_laryngoscopy', 'hearing_aid_fitting')),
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
CREATE INDEX ent_form_page_idx ON specialties.ent_form_record (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX ent_form_patient_idx ON specialties.ent_form_record (tenant_id, patient_id, recorded_at DESC);

SELECT platform.enable_tenant_rls('specialties.ent_form_record');
GRANT SELECT, INSERT, UPDATE ON specialties.ent_form_record TO opes_app;   -- clinical record: revisable (If-Match), never deleted

