-- Module 86: partner endpoint registry. Clinic-entered reference data only: nothing here is called, no credentials are stored, no clinical data.
CREATE TABLE research_ctms.interop_partner_endpoint (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          bigint GENERATED ALWAYS AS IDENTITY,
    name        varchar(120) NOT NULL CHECK (btrim(name) <> ''),
    protocol    varchar(30)  NOT NULL CHECK (protocol IN ('HL7-FHIR-R4', 'DHIS2-REST', 'MINSANTE-MPI-SOAP/REST')),
    base_url    varchar(500) NOT NULL CHECK (base_url ~ '^https://'),
    active      boolean      NOT NULL DEFAULT true,
    version     integer      NOT NULL DEFAULT 1,
    created_by  varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    UNIQUE (tenant_id, name)
);
CREATE INDEX interop_partner_endpoint_idx ON research_ctms.interop_partner_endpoint (tenant_id, protocol, id);
GRANT SELECT, INSERT, UPDATE ON research_ctms.interop_partner_endpoint TO opes_app;      -- no DELETE
SELECT platform.enable_tenant_rls('research_ctms.interop_partner_endpoint');
