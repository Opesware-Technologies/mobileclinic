-- Pass 11a (D528): Module 25 dental & oral health (blueprint 2.22). The blueprint names these forms but no fields: each record stores the form code, notes and a
-- JSON-object answers payload (shape-checked only). No status machine (the blueprint states none), no clinical rule.

CREATE TABLE specialties.dental_form_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120),
    form_type          varchar(60)  NOT NULL CHECK (form_type IN ('odontogram', 'periodontal_chart', 'endodontic_treatment', 'dental_lab_work_order', 'orthodontic_treatment_plan')),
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
CREATE INDEX dental_form_page_idx ON specialties.dental_form_record (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX dental_form_patient_idx ON specialties.dental_form_record (tenant_id, patient_id, recorded_at DESC);

SELECT platform.enable_tenant_rls('specialties.dental_form_record');
GRANT SELECT, INSERT, UPDATE ON specialties.dental_form_record TO opes_app;   -- clinical record: revisable (If-Match), never deleted

