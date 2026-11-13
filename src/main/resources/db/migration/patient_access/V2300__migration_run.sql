-- Pass 3A-1e: audit trail of data-migration runs (browser/localStorage export -> typed tables). Append-only.
CREATE TABLE patient_access.migration_run (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    facility_id varchar(64),
    actor       varchar(120) NOT NULL,
    dry_run     boolean      NOT NULL,
    started_at  timestamptz  NOT NULL DEFAULT now(),
    report      jsonb        NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
SELECT platform.enable_tenant_rls('patient_access.migration_run');
GRANT SELECT, INSERT ON patient_access.migration_run TO opes_app;
