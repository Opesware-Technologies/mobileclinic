-- Native in-app sign-in: failed-attempt counters of the lockout (security review of PR #342, finding 2). Counters are keyed on the RESOLVED Keycloak
-- subject (after the identifier lookup), so every spelling of an identifier (national / E.164 / 00-prefixed phone, staff ID with or without the dash,
-- email) shares one counter, and they survive restarts and replicas. One row per (tenant, subject); the window restarts when the first failure is older
-- than the lockout window. No identifier, password or code is stored. Forced tenant RLS: the broker writes bound to the account's tenant (known from the
-- lookup); no cross-tenant lookup policy is needed.
CREATE TABLE platform.native_auth_failure (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    subject_id       varchar(120) NOT NULL,
    failure_count    integer      NOT NULL CHECK (failure_count >= 0),
    first_failure_at timestamptz  NOT NULL,
    last_failure_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, subject_id)
);
CREATE INDEX native_auth_failure_last_idx ON platform.native_auth_failure (tenant_id, last_failure_at DESC, subject_id DESC);
SELECT platform.enable_tenant_rls('platform.native_auth_failure');
GRANT SELECT, INSERT, UPDATE, DELETE ON platform.native_auth_failure TO opes_app;
