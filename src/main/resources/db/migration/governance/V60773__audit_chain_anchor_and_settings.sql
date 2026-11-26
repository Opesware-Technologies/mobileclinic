-- Audit trail upgrade (feat/audit-trail).
-- 1. governance.audit_chain_anchor: one HMAC-signed chain head per tenant, chain and day, written by the scheduled verify job (AuditChainVerifyJob). Kept apart
--    from the chain so an attacker who rewrites audit_entry AND audit_chain_head still cannot forge the signed heads (the key lives outside the database:
--    OPES_AUDIT_ANCHOR_KEY). Append-only: no UPDATE/DELETE grant and a refusing trigger. Ids, counts, hashes and times only.
-- 2. governance.audit_settings: per-tenant audit display settings. patient_access_log_visible (default false): the patient portal "who viewed my record"
--    view (and the patient's own Health Chat disclosures) is hidden until an admin turns it on.
CREATE TABLE governance.audit_chain_anchor (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    chain       varchar(10)  NOT NULL CHECK (chain IN ('tenant', 'platform')),
    anchor_date date         NOT NULL,
    last_seq    bigint       NOT NULL CHECK (last_seq >= 0),
    last_hash   char(64)     NOT NULL CHECK (last_hash ~ '^[0-9a-f]{64}$'),
    hmac        char(64)     NOT NULL CHECK (hmac ~ '^[0-9a-f]{64}$'),
    key_id      varchar(40)  NOT NULL CHECK (key_id ~ '^[A-Za-z0-9._-]{1,40}$'),
    created_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, chain, anchor_date)
);
CREATE INDEX audit_chain_anchor_time_idx ON governance.audit_chain_anchor (tenant_id, created_at DESC);
CREATE FUNCTION governance.audit_chain_anchor_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'governance.audit_chain_anchor is append-only' USING ERRCODE = 'insufficient_privilege';
END
$$;
CREATE TRIGGER audit_chain_anchor_no_update_delete BEFORE UPDATE OR DELETE ON governance.audit_chain_anchor FOR EACH ROW EXECUTE FUNCTION governance.audit_chain_anchor_immutable();
CREATE TRIGGER audit_chain_anchor_no_truncate BEFORE TRUNCATE ON governance.audit_chain_anchor FOR EACH STATEMENT EXECUTE FUNCTION governance.audit_chain_anchor_immutable();
SELECT platform.enable_tenant_rls('governance.audit_chain_anchor');
GRANT SELECT, INSERT ON governance.audit_chain_anchor TO opes_app;

CREATE TABLE governance.audit_settings (
    tenant_id                  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    patient_access_log_visible boolean      NOT NULL DEFAULT false,
    updated_by                 varchar(120) NOT NULL,
    updated_at                 timestamptz  NOT NULL,
    version                    integer      NOT NULL CHECK (version >= 1),
    PRIMARY KEY (tenant_id)
);
SELECT platform.enable_tenant_rls('governance.audit_settings');
GRANT SELECT, INSERT, UPDATE ON governance.audit_settings TO opes_app;
