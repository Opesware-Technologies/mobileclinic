-- API as a product, part 1 (Pass 7.1/7.2): partner API clients, hashed keys, per-key scopes, usage metering.
-- Everything is tenant scoped with RLS (read AND write). The feature is OFF unless the platform property
-- opes.api-keys.enabled=true AND the tenant flag api.keys is on. No key secret is ever stored: only SHA-256(secret).

-- Control-plane catalogue (no tenant data). Names = x-opes-product values of openapi/opes-v1.json (grantable ones).
CREATE TABLE platform.api_products (
    product_id   varchar(60) PRIMARY KEY,
    display_name varchar(120) NOT NULL
);
INSERT INTO platform.api_products (product_id, display_name) VALUES
    ('analytics-ai', 'Analytics and AI'),
    ('billing-claims', 'Billing and claims'),
    ('de-identified-research-data', 'De-identified research data'),
    ('billing-payments', 'Billing and payments'),
    ('clinical-records', 'Clinical records'),
    ('e-prescribing-pharmacy', 'e-Prescribing and pharmacy'),
    ('hr-payroll', 'HR and payroll'),
    ('inpatient-ward-management', 'Inpatient and ward management'),
    ('lab-imaging-results', 'Lab and imaging results'),
    ('patient-health-id', 'Patient and Health ID'),
    ('patient-messaging', 'Patient messaging'),
    ('platform-governance', 'Platform governance'),
    ('public-health-surveillance', 'Public health reporting'),
    ('resource-scheduling', 'Resource scheduling'),
    ('specialty-programs', 'Specialty programmes');
GRANT SELECT ON platform.api_products TO opes_app;
-- Constant catalogue, no tenant data: readable only inside a tenant-bound transaction (not an unconditional policy), never writable by the app role.
ALTER TABLE platform.api_products ENABLE ROW LEVEL SECURITY;
ALTER TABLE platform.api_products FORCE ROW LEVEL SECURITY;
CREATE POLICY catalogue_read ON platform.api_products FOR SELECT TO opes_app USING (platform.current_tenant_id() IS NOT NULL);

-- A partner application of one tenant. facility_ids empty = whole tenant (facility scope is optional).
CREATE TABLE platform.api_clients (
    tenant_id             varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    client_id             varchar(36)  NOT NULL,
    name                  varchar(120) NOT NULL CHECK (length(btrim(name)) > 0),
    status                varchar(10)  NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'revoked')),
    facility_ids          text[]       NOT NULL DEFAULT '{}',
    rate_limit_per_minute int          CHECK (rate_limit_per_minute IS NULL OR rate_limit_per_minute BETWEEN 1 AND 100000),
    created_by            varchar(120) NOT NULL,
    created_at            timestamptz  NOT NULL,
    revoked_at            timestamptz,
    revoked_by            varchar(120),
    PRIMARY KEY (tenant_id, client_id),
    CONSTRAINT api_client_revocation CHECK ((status = 'revoked') = (revoked_at IS NOT NULL))
);
CREATE UNIQUE INDEX api_clients_active_name_uq ON platform.api_clients (tenant_id, lower(name)) WHERE status = 'active';

-- Keys: several per client so a rotation can overlap. Only the hash is stored; prefix is the public lookup handle.
CREATE TABLE platform.api_keys (
    tenant_id   varchar(64)  NOT NULL,
    key_id      varchar(36)  NOT NULL,
    client_id   varchar(36)  NOT NULL,
    prefix      varchar(10)  NOT NULL CHECK (prefix ~ '^[a-z0-9]{10}$'),
    secret_hash char(64)     NOT NULL CHECK (secret_hash ~ '^[0-9a-f]{64}$'),
    created_by  varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    expires_at  timestamptz  NOT NULL,
    revoked_at  timestamptz,
    revoked_by  varchar(120),
    rotated_to  varchar(36),
    PRIMARY KEY (tenant_id, key_id),
    FOREIGN KEY (tenant_id, client_id) REFERENCES platform.api_clients (tenant_id, client_id),
    CONSTRAINT api_key_expiry_after_creation CHECK (expires_at > created_at),
    CONSTRAINT api_key_revocation_actor CHECK ((revoked_at IS NULL) = (revoked_by IS NULL))
);
CREATE UNIQUE INDEX api_keys_prefix_uq ON platform.api_keys (prefix);
CREATE INDEX api_keys_client_idx ON platform.api_keys (tenant_id, client_id, key_id);

-- Scopes: one row per (key, product). The FK keeps scopes to real products; access is read or write.
CREATE TABLE platform.api_key_scopes (
    tenant_id  varchar(64) NOT NULL,
    key_id     varchar(36) NOT NULL,
    product_id varchar(60) NOT NULL REFERENCES platform.api_products (product_id),
    access     varchar(5)  NOT NULL CHECK (access IN ('read', 'write')),
    PRIMARY KEY (tenant_id, key_id, product_id),
    FOREIGN KEY (tenant_id, key_id) REFERENCES platform.api_keys (tenant_id, key_id)
);

-- Usage metering: append-only events, no payload, no patient or staff data, no IP, no key material.
CREATE TABLE platform.api_usage_events (
    event_id    uuid         PRIMARY KEY,
    tenant_id   varchar(64)  NOT NULL,
    key_id      varchar(36)  NOT NULL,
    client_id   varchar(36)  NOT NULL,
    product_id  varchar(60)  REFERENCES platform.api_products (product_id),
    http_method varchar(7)   NOT NULL,
    status_code smallint     NOT NULL CHECK (status_code BETWEEN 100 AND 599),
    outcome     varchar(12)  NOT NULL CHECK (outcome IN ('ok', 'error', 'forbidden', 'rate_limited')),
    occurred_at timestamptz  NOT NULL,
    FOREIGN KEY (tenant_id, key_id) REFERENCES platform.api_keys (tenant_id, key_id)
);
CREATE INDEX api_usage_tenant_time_idx ON platform.api_usage_events (tenant_id, occurred_at);

-- Immutable secrets: a key's hash, prefix and tenant can never change; expiry can only be shortened; revocation is final.
CREATE FUNCTION platform.api_keys_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.tenant_id <> OLD.tenant_id OR NEW.key_id <> OLD.key_id OR NEW.client_id <> OLD.client_id
       OR NEW.prefix <> OLD.prefix OR NEW.secret_hash <> OLD.secret_hash OR NEW.created_at <> OLD.created_at THEN
        RAISE EXCEPTION 'api key identity and secret hash are immutable';
    END IF;
    IF NEW.expires_at > OLD.expires_at THEN
        RAISE EXCEPTION 'api key expiry can only be shortened';
    END IF;
    IF OLD.revoked_at IS NOT NULL AND (NEW.revoked_at IS DISTINCT FROM OLD.revoked_at OR NEW.revoked_by IS DISTINCT FROM OLD.revoked_by) THEN
        RAISE EXCEPTION 'api key revocation is final';
    END IF;
    RETURN NEW;
END
$$;
CREATE TRIGGER api_keys_guard BEFORE UPDATE ON platform.api_keys FOR EACH ROW EXECUTE FUNCTION platform.api_keys_guard();

SELECT platform.enable_tenant_rls('platform.api_clients');
SELECT platform.enable_tenant_rls('platform.api_keys');
SELECT platform.enable_tenant_rls('platform.api_key_scopes');
SELECT platform.enable_tenant_rls('platform.api_usage_events');

-- Authentication looks a key up by its public prefix BEFORE the tenant is known. This SELECT-only policy exposes exactly the
-- rows whose prefix equals the transaction-local app.api_key_prefix (set only by the key authenticator); writes stay tenant-bound.
CREATE POLICY api_key_auth_lookup ON platform.api_keys AS PERMISSIVE FOR SELECT
    USING (prefix = NULLIF(current_setting('app.api_key_prefix', true), ''));

GRANT SELECT, INSERT ON platform.api_clients TO opes_app;
GRANT UPDATE (status, revoked_at, revoked_by) ON platform.api_clients TO opes_app;
GRANT SELECT, INSERT ON platform.api_keys TO opes_app;
GRANT UPDATE (expires_at, revoked_at, revoked_by, rotated_to) ON platform.api_keys TO opes_app;
GRANT SELECT, INSERT ON platform.api_key_scopes TO opes_app;
-- Usage events are insert-only for the app role.
GRANT SELECT, INSERT ON platform.api_usage_events TO opes_app;
