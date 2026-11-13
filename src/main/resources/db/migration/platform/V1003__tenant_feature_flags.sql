-- Per-tenant feature flags; absence of a row means OFF. Module API switches use flag names api.<module>.
CREATE TABLE platform.tenant_feature_flags (
    tenant_id  varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    flag       varchar(80) NOT NULL,
    enabled    boolean     NOT NULL DEFAULT false,
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, flag)
);
SELECT platform.enable_tenant_rls('platform.tenant_feature_flags');
GRANT SELECT ON platform.tenant_feature_flags TO opes_app;
