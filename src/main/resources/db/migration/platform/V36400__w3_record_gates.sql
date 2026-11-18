-- W3 (D1050): per-tenant record-control gates for the laboratory, radiology, inpatient and consultation controls. Default OFF = absence of a row.
-- A change is kept in an append-only history (who, when, from/to, sign-off reference, policy version). No clinical value is defined here.
CREATE TABLE platform.w3_gate (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    gate              varchar(40)  NOT NULL CHECK (gate IN ('lab_release_workflow', 'radiology_signed_reports', 'inpatient_bed_controls', 'consultation_record_controls')),
    enabled           boolean      NOT NULL,
    signoff_reference varchar(300),
    policy_version    varchar(80),
    changed_by        varchar(120) NOT NULL,
    changed_at        timestamptz  NOT NULL,
    version           bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, gate),
    CHECK (NOT enabled OR (btrim(coalesce(signoff_reference, '')) <> '' AND btrim(coalesce(policy_version, '')) <> ''))
);
CREATE TABLE platform.w3_gate_history (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(64)  NOT NULL,
    gate              varchar(40)  NOT NULL,
    from_enabled      boolean      NOT NULL,
    to_enabled        boolean      NOT NULL,
    signoff_reference varchar(300),
    policy_version    varchar(80),
    changed_by        varchar(120) NOT NULL,
    changed_at        timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX w3_gate_history_idx ON platform.w3_gate_history (tenant_id, changed_at DESC, id DESC);
SELECT platform.enable_tenant_rls('platform.w3_gate');
SELECT platform.enable_tenant_rls('platform.w3_gate_history');
GRANT SELECT, INSERT, UPDATE ON platform.w3_gate TO opes_app;
GRANT SELECT, INSERT ON platform.w3_gate_history TO opes_app;   -- append-only
