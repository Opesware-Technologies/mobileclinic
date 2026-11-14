-- D650: configurable blueprint registers (modules 75-100 batch B). One generic record table + one clinic-configurable catalogue table, shared by every register
-- module and separated by the `module` column (the per-module switch is the flag api.<module>). The blueprint names forms but lists no fields, so the form
-- data is a JSON object; no clinical value, threshold or code list is seeded.
CREATE TABLE governance.register_record (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    module      varchar(40)  NOT NULL CHECK (btrim(module) <> ''),
    form_key    varchar(80)  NOT NULL CHECK (btrim(form_key) <> ''),
    facility_id varchar(64),
    title       varchar(200) NOT NULL CHECK (btrim(title) <> ''),
    subject_ref varchar(120),
    data        jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(data) = 'object'),
    status      varchar(40)  NOT NULL CHECK (btrim(status) <> ''),
    created_by_actor varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    updated_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX register_record_page_idx ON governance.register_record (tenant_id, module, created_at DESC, id DESC);
CREATE INDEX register_record_form_idx ON governance.register_record (tenant_id, module, form_key, status);

CREATE TABLE governance.register_catalogue_entry (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    module        varchar(40)  NOT NULL CHECK (btrim(module) <> ''),
    catalogue_key varchar(60)  NOT NULL CHECK (btrim(catalogue_key) <> ''),
    code          varchar(60)  NOT NULL CHECK (btrim(code) <> ''),
    label_en      varchar(200) NOT NULL CHECK (btrim(label_en) <> ''),
    label_fr      varchar(200),
    active        boolean      NOT NULL DEFAULT true,
    created_by_actor varchar(120) NOT NULL,
    created_at    timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX register_catalogue_code_uq ON governance.register_catalogue_entry (tenant_id, module, catalogue_key, lower(code));
CREATE INDEX register_catalogue_page_idx ON governance.register_catalogue_entry (tenant_id, module, created_at DESC, id DESC);

SELECT platform.enable_tenant_rls('governance.register_record');
SELECT platform.enable_tenant_rls('governance.register_catalogue_entry');
GRANT SELECT, INSERT, UPDATE ON governance.register_record TO opes_app;
GRANT SELECT, INSERT ON governance.register_catalogue_entry TO opes_app;
