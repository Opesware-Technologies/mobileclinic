-- Pass 4C: audit trail of data-migration runs for every module (legacy TypeScript export -> typed tables). Append-only; the per-run report (counts, rejections, checksums) is the reconciliation evidence.
CREATE TABLE platform.migration_run (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    module      varchar(60)  NOT NULL,
    facility_id varchar(64),
    actor       varchar(120) NOT NULL,
    dry_run     boolean      NOT NULL,
    started_at  timestamptz  NOT NULL DEFAULT now(),
    report      jsonb        NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX migration_run_module_idx ON platform.migration_run (tenant_id, module, started_at DESC);
SELECT platform.enable_tenant_rls('platform.migration_run');
GRANT SELECT, INSERT ON platform.migration_run TO opes_app;
