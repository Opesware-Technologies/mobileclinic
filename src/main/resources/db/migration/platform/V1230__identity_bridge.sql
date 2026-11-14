-- Identity bridge (8A, D230-D241, docs/IDENTITY_THREAT_MODEL.md). Server-side membership: links an EXTERNAL subject (issuer + subject of a verified
-- token, e.g. a Firebase uid) to exactly one tenant, a facility scope and login roles. In membership mode this table is the ONLY source of the tenant
-- binding of a request; nothing the client sends is. Catalogue roles stay in platform.role_assignment_events (V1087), keyed by the same subject.
-- No personal data beyond an optional display label: no e-mail, no phone, no credential of any kind.

CREATE TABLE platform.identity_users (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    user_id      uuid         NOT NULL,
    issuer       varchar(200) NOT NULL CHECK (issuer ~ '^https://[^[:space:]]+$' OR issuer ~ '^[a-z][a-z0-9-]{2,60}$'),
    subject      varchar(128) NOT NULL CHECK (length(btrim(subject)) > 0 AND subject = btrim(subject)),
    label        varchar(160),
    status       varchar(10)  NOT NULL CHECK (status IN ('active', 'suspended', 'disabled')),
    login_roles  text[]       NOT NULL DEFAULT '{}'
                 CHECK (login_roles <@ ARRAY['saas_admin', 'research_officer', 'admin', 'clinician', 'patient', 'fhir_partner', 'platform_admin']::text[]),
    facility_ids text[]       NOT NULL DEFAULT '{}' CHECK (array_position(facility_ids, NULL) IS NULL),
    version      bigint       NOT NULL DEFAULT 1 CHECK (version >= 1),
    created_at   timestamptz  NOT NULL,
    created_by   varchar(120) NOT NULL,
    updated_at   timestamptz  NOT NULL,
    updated_by   varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, user_id),
    -- One identity, one tenant, across ALL tenants: a subject can never pick between two memberships (threat T15).
    CONSTRAINT identity_users_subject_uq UNIQUE (issuer, subject)
);

-- Append-only membership history: every creation, status change and access change, with the full resulting state.
CREATE TABLE platform.identity_membership_events (
    seq          bigint GENERATED ALWAYS AS IDENTITY,
    event_id     uuid         PRIMARY KEY,
    tenant_id    varchar(64)  NOT NULL,
    user_id      uuid         NOT NULL,
    action       varchar(16)  NOT NULL CHECK (action IN ('created', 'status_changed', 'access_changed')),
    status       varchar(10)  NOT NULL CHECK (status IN ('active', 'suspended', 'disabled')),
    login_roles  text[]       NOT NULL,
    facility_ids text[]       NOT NULL,
    version      bigint       NOT NULL,
    actor_id     varchar(120) NOT NULL CHECK (length(btrim(actor_id)) > 0),
    reason       varchar(500),
    occurred_at  timestamptz  NOT NULL,
    FOREIGN KEY (tenant_id, user_id) REFERENCES platform.identity_users (tenant_id, user_id),
    UNIQUE (tenant_id, user_id, version)
);
CREATE INDEX identity_membership_events_user_idx ON platform.identity_membership_events (tenant_id, user_id, seq);

CREATE FUNCTION platform.identity_events_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'identity membership history is append-only (% on %)', TG_OP, TG_TABLE_NAME;
END
$$;
CREATE TRIGGER identity_membership_events_immutable BEFORE UPDATE OR DELETE ON platform.identity_membership_events
    FOR EACH ROW EXECUTE FUNCTION platform.identity_events_immutable();

-- A membership row is never deleted and never moves: tenant, id, issuer, subject and creation data are frozen; every change bumps the version by one.
CREATE FUNCTION platform.identity_users_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'identity users are never deleted (set status disabled)'; END IF;
    IF NEW.tenant_id <> OLD.tenant_id OR NEW.user_id <> OLD.user_id OR NEW.issuer <> OLD.issuer OR NEW.subject <> OLD.subject
            OR NEW.created_at <> OLD.created_at OR NEW.created_by <> OLD.created_by THEN
        RAISE EXCEPTION 'identity of a membership is immutable';
    END IF;
    IF NEW.version <> OLD.version + 1 THEN RAISE EXCEPTION 'membership version must increase by one'; END IF;
    RETURN NEW;
END
$$;
CREATE TRIGGER identity_users_guard BEFORE UPDATE OR DELETE ON platform.identity_users FOR EACH ROW EXECUTE FUNCTION platform.identity_users_guard();

SELECT platform.enable_tenant_rls('platform.identity_users');
SELECT platform.enable_tenant_rls('platform.identity_membership_events');

-- Authentication resolves a subject BEFORE the tenant is known (same shape as api_key_auth_lookup, V1050). This SELECT-only policy exposes exactly
-- the one row whose issuer AND subject equal the transaction-local settings, which only the authenticator sets after verifying the token signature.
CREATE POLICY identity_auth_lookup ON platform.identity_users AS PERMISSIVE FOR SELECT
    USING (issuer = NULLIF(current_setting('app.identity_issuer', true), '') AND subject = NULLIF(current_setting('app.identity_subject', true), ''));

GRANT SELECT, INSERT ON platform.identity_users TO opes_app;
GRANT UPDATE (label, status, login_roles, facility_ids, version, updated_at, updated_by) ON platform.identity_users TO opes_app;
GRANT SELECT, INSERT ON platform.identity_membership_events TO opes_app;

-- Control-plane status of the tenant bound to the CURRENT transaction (NULL = the tenant has no control-plane record, e.g. provisioned by owner SQL).
-- Narrow by construction: no argument, so a caller can only ask about the tenant it is already bound to. Owned by the control-plane role (V1070),
-- whose policy on cp_subscriptions matches only while running as that role.
CREATE FUNCTION platform.identity_tenant_status() RETURNS text
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = pg_catalog
AS $$ SELECT s.status::text FROM platform.cp_subscriptions s WHERE s.tenant_id = NULLIF(current_setting('app.tenant_id', true), '') $$;

GRANT opes_platform_admin TO CURRENT_USER;
GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.identity_tenant_status() OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;

REVOKE ALL ON FUNCTION platform.identity_tenant_status() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.identity_tenant_status() TO opes_app;
