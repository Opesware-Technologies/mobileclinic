-- D1590: integration gateway (config only). gateway_node = endpoint METADATA per tenant (no secrets: secret_ref is a name, never a value; no outbound calls in this slice).
-- interop_test_run = insert-only log of a recorded test run (result is supplied by the operator; the server dispatches nothing).
CREATE TABLE patient_access.gateway_node (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    name         varchar(120) NOT NULL CHECK (btrim(name) <> ''),
    kind         varchar(10)  NOT NULL CHECK (kind IN ('mpi', 'fhir', 'hl7v2', 'other')),
    endpoint_url varchar(500) NOT NULL CHECK (endpoint_url ~ '^https://'),
    secret_ref   varchar(120),
    enabled      boolean      NOT NULL DEFAULT false,
    version      bigint       NOT NULL DEFAULT 1,
    created_by   varchar(120) NOT NULL,
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX gateway_node_name_uq ON patient_access.gateway_node (tenant_id, lower(name));
SELECT platform.enable_tenant_rls('patient_access.gateway_node');
GRANT SELECT, INSERT, UPDATE, DELETE ON patient_access.gateway_node TO opes_app;

CREATE TABLE patient_access.interop_test_run (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id         varchar(120) NOT NULL,
    node_id    varchar(120) NOT NULL,
    outcome    varchar(8)   NOT NULL CHECK (outcome IN ('passed', 'failed', 'skipped')),
    note       varchar(500),
    recorded_by varchar(120) NOT NULL,
    recorded_at timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, node_id) REFERENCES patient_access.gateway_node (tenant_id, id)
);
CREATE INDEX interop_test_run_node_idx ON patient_access.interop_test_run (tenant_id, node_id, recorded_at DESC);
SELECT platform.enable_tenant_rls('patient_access.interop_test_run');
GRANT SELECT, INSERT ON patient_access.interop_test_run TO opes_app;
