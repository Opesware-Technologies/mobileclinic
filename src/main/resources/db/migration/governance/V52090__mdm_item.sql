-- Module 83 Master Data Items: draft -> approved by a steward -> retired with a reason; (domain, code) is unique per tenant.
-- Basis (verification required, written from memory of the published text): ISO 8000-110:2021 (master data quality, exchange of characteristic data) and DAMA-DMBOK 2 (data stewardship)
-- Rules are 'pending' in docs/CERTIFICATION_REGISTER.md. No domain list or code format is built in: domains and codes are typed by the data steward.
CREATE TABLE governance.mdm_item (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    domain varchar(40) NOT NULL CHECK (btrim(domain) <> ''),
    code varchar(60) NOT NULL CHECK (btrim(code) <> ''),
    name_en varchar(200) NOT NULL CHECK (btrim(name_en) <> ''),
    name_fr varchar(200) NOT NULL CHECK (btrim(name_fr) <> ''),
    approval_note varchar(500),
    retirement_reason varchar(500),
    approval_by varchar(120),
    approval_at timestamptz,
    retirement_by varchar(120),
    retirement_at timestamptz,
    status       varchar(30)  NOT NULL CHECK (status IN ('draft', 'approved', 'retired')),
    created_by   varchar(120) NOT NULL,
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL,
    version      bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX mdm_item_page_idx ON governance.mdm_item (tenant_id, status, created_at DESC, id DESC);
CREATE UNIQUE INDEX mdm_item_unique_idx ON governance.mdm_item (tenant_id, domain, code);
SELECT platform.enable_tenant_rls('governance.mdm_item');
GRANT SELECT, INSERT, UPDATE ON governance.mdm_item TO opes_app;      -- never deleted
