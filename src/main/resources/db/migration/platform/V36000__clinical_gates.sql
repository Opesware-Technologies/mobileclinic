-- W1 (D1000-D1004): per-tenant clinical logic gates. Default OFF = absence of a row. A change is recorded in the append-only history (who, when, from/to,
-- sign-off reference, policy version). No clinical value is defined here.
CREATE TABLE platform.clinical_gate (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    gate              varchar(40)  NOT NULL CHECK (gate IN ('triage_scoring', 'decision_support_alerts', 'news2_scoring', 'dosing_suggestions', 'paediatric_auto_dose')),
    enabled           boolean      NOT NULL,
    signoff_reference varchar(300),
    policy_version    varchar(80),
    changed_by        varchar(120) NOT NULL,
    changed_at        timestamptz  NOT NULL,
    version           bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, gate),
    CHECK (NOT enabled OR (btrim(coalesce(signoff_reference, '')) <> '' AND btrim(coalesce(policy_version, '')) <> ''))
);
CREATE TABLE platform.clinical_gate_history (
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
CREATE INDEX clinical_gate_history_idx ON platform.clinical_gate_history (tenant_id, changed_at DESC, id DESC);
SELECT platform.enable_tenant_rls('platform.clinical_gate');
SELECT platform.enable_tenant_rls('platform.clinical_gate_history');
GRANT SELECT, INSERT, UPDATE ON platform.clinical_gate TO opes_app;
GRANT SELECT, INSERT ON platform.clinical_gate_history TO opes_app;   -- append-only
