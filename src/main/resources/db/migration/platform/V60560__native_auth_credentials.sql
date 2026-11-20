-- Native in-app sign-in (owner requirement: users sign in inside the mobile app, never redirected to a website). Two credential stores of the
-- server-side auth broker; Keycloak stays the identity provider (passwords and Keycloak-hosted OTP never leave it).
--
-- native_passkey: WebAuthn / FIDO2 public-key credentials registered by a signed-in user (attested credential data = credential id + COSE public key,
--   no private material), with the signature counter (clone detection), a user-visible name and soft revocation.
-- native_totp: an RFC 6238 authenticator secret enrolled from the app for users without a Keycloak OTP credential, stored ENCRYPTED (AES-256-GCM,
--   key from OPES_NATIVE_TOTP_KEY, never in the database), with the last accepted time step (a code is never accepted twice).
--
-- Forced tenant RLS (opes_app is NOBYPASSRLS). Sign-in happens BEFORE the tenant is known, so each table also has ONE narrow SELECT-only lookup policy
-- (same shape as api_key_auth_lookup V1050 and user_membership_auth_lookup V1230): it exposes exactly the row whose key equals a transaction-local
-- setting that only the broker sets (app.native_passkey_credential = the credential id presented by the authenticator; app.native_auth_subject = the
-- Keycloak subject resolved server-side). Every write runs bound to the row's tenant. No PHI here.
CREATE TABLE platform.native_passkey (
    tenant_id                varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    passkey_id               uuid         NOT NULL,
    subject_id               varchar(120) NOT NULL,
    credential_id            varchar(1400) NOT NULL CHECK (credential_id ~ '^[A-Za-z0-9_-]+$' AND length(credential_id) BETWEEN 16 AND 1400),
    name                     varchar(64)  NOT NULL CHECK (length(btrim(name)) > 0),
    attested_credential_data bytea        NOT NULL,
    user_handle              bytea        NOT NULL,
    sign_count               bigint       NOT NULL DEFAULT 0 CHECK (sign_count >= 0),
    uv_initialized           boolean      NOT NULL DEFAULT true,
    backup_eligible          boolean,
    backup_state             boolean,
    transports               text[]       NOT NULL DEFAULT '{}',
    created_at               timestamptz  NOT NULL,
    last_used_at             timestamptz,
    revoked_at               timestamptz,
    revoked_by               varchar(120),
    version                  bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, passkey_id)
);
-- a credential id identifies one authenticator key everywhere (the lookup must be unambiguous across tenants)
CREATE UNIQUE INDEX native_passkey_credential_uq ON platform.native_passkey (credential_id);
CREATE INDEX native_passkey_subject_idx ON platform.native_passkey (tenant_id, subject_id, created_at DESC);
SELECT platform.enable_tenant_rls('platform.native_passkey');
CREATE POLICY native_passkey_auth_lookup ON platform.native_passkey AS PERMISSIVE FOR SELECT
    USING (credential_id = NULLIF(current_setting('app.native_passkey_credential', true), '') AND revoked_at IS NULL);
GRANT SELECT, INSERT, UPDATE ON platform.native_passkey TO opes_app;

CREATE TABLE platform.native_totp (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    subject_id        varchar(120) NOT NULL,
    secret_ciphertext bytea        NOT NULL,
    last_step         bigint       NOT NULL DEFAULT 0,
    created_at        timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, subject_id)
);
CREATE UNIQUE INDEX native_totp_subject_uq ON platform.native_totp (subject_id);
CREATE INDEX native_totp_created_idx ON platform.native_totp (tenant_id, created_at DESC, subject_id DESC);
SELECT platform.enable_tenant_rls('platform.native_totp');
CREATE POLICY native_totp_auth_lookup ON platform.native_totp AS PERMISSIVE FOR SELECT
    USING (subject_id = NULLIF(current_setting('app.native_auth_subject', true), ''));
GRANT SELECT, INSERT, UPDATE ON platform.native_totp TO opes_app;
