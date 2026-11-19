-- Patient portal: per-patient read receipt of a RELEASED result (lab order or imaging study). Insert-only; first view wins.
CREATE TABLE diagnostics.portal_result_seen (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    patient_id   varchar(120) NOT NULL,
    result_kind  varchar(10)  NOT NULL CHECK (result_kind IN ('lab', 'imaging')),
    result_id    varchar(120) NOT NULL,
    seen_by      varchar(200) NOT NULL,
    seen_at      timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, patient_id, result_kind, result_id)
);
SELECT platform.enable_tenant_rls('diagnostics.portal_result_seen');
GRANT SELECT, INSERT ON diagnostics.portal_result_seen TO opes_app;
