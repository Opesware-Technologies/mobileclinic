-- Reporting configuration per tenant (FieldCoverageMap / PrivacyExposureMap read model). The minimum cell size has no default: unset => the coverage read model refuses.
CREATE TABLE analytics_ai.reporting_config (
    tenant_id      varchar(64)  PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    min_cell_size  int          NOT NULL CHECK (min_cell_size >= 1),
    version        bigint       NOT NULL CHECK (version >= 1),
    updated_by     varchar(120) NOT NULL,
    updated_at     timestamptz  NOT NULL DEFAULT now()
);
SELECT platform.enable_tenant_rls('analytics_ai.reporting_config');
GRANT SELECT, INSERT, UPDATE ON analytics_ai.reporting_config TO opes_app;
