-- Document templates: clinic-entered content only (no seeded or invented text). Mutable head row + append-only version history.
CREATE TABLE governance.document_template (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    facility_id varchar(64),
    name        varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    template_type varchar(40) NOT NULL CHECK (btrim(template_type) <> ''),
    content     text         NOT NULL CHECK (btrim(content) <> '' AND length(content) <= 65536),
    status      varchar(12)  NOT NULL DEFAULT 'active' CHECK (status IN ('active','retired')),
    version     bigint       NOT NULL DEFAULT 1,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(120) NOT NULL,
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX document_template_page_idx ON governance.document_template (tenant_id, created_at DESC, id DESC);

CREATE TABLE governance.document_template_version (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    template_id varchar(120) NOT NULL,
    version     bigint       NOT NULL,
    name        varchar(200) NOT NULL,
    content     text         NOT NULL,
    status      varchar(12)  NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, template_id, version),
    FOREIGN KEY (tenant_id, template_id) REFERENCES governance.document_template (tenant_id, id)
);
CREATE INDEX document_template_version_page_idx ON governance.document_template_version (tenant_id, template_id, created_at DESC);
SELECT platform.enable_tenant_rls('governance.document_template');
SELECT platform.enable_tenant_rls('governance.document_template_version');
GRANT SELECT, INSERT, UPDATE ON governance.document_template TO opes_app;      -- never DELETE: retire instead
GRANT SELECT, INSERT ON governance.document_template_version TO opes_app;      -- append-only history
