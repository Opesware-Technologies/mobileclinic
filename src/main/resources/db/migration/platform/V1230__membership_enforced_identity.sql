-- Membership-enforced identity bridge (8A part 2, D237-D249, docs/IDENTITY_THREAT_MODEL.md part 2). ADDITIVE on V1088 (user_memberships, D232):
-- the same authoritative record can now be read by the AUTHENTICATOR on every request (opes.security.identity.claim-source=membership), so that
-- tenant, facility scope and roles need not travel as custom claims, a suspended user is refused on the next request, and a deprovisioned tenant
-- fails closed. Nothing here changes the claims-publishing flow of D232. No personal data is added.

-- Login roles: the roles the modules check today (ctx.roles(): admin, clinician, ...). Catalogue roles stay in role_assignment_events (D142).
ALTER TABLE platform.user_memberships
    ADD COLUMN login_roles text[] NOT NULL DEFAULT '{}'
        CHECK (login_roles <@ ARRAY['saas_admin', 'research_officer', 'admin', 'clinician', 'patient', 'fhir_partner', 'platform_admin']::text[]);
GRANT UPDATE (login_roles) ON platform.user_memberships TO opes_app;

ALTER TABLE platform.user_membership_events DROP CONSTRAINT user_membership_events_action_check;
ALTER TABLE platform.user_membership_events ADD CONSTRAINT user_membership_events_action_check
    CHECK (action IN ('create', 'suspend', 'reactivate', 'set_facilities', 'rename', 'claims_publish', 'set_login_roles'));

-- A membership is never deleted and never moves to another tenant or subject; every change bumps the version by exactly one (the optimistic
-- lock cannot be skipped by a careless UPDATE). Binds the owner role too.
CREATE FUNCTION platform.user_memberships_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'user memberships are never deleted (suspend instead)'; END IF;
    IF NEW.tenant_id <> OLD.tenant_id OR NEW.subject_id <> OLD.subject_id OR NEW.created_at <> OLD.created_at OR NEW.created_by <> OLD.created_by THEN
        RAISE EXCEPTION 'identity of a membership is immutable';
    END IF;
    IF NEW.version <> OLD.version + 1 THEN RAISE EXCEPTION 'membership version must increase by one'; END IF;
    RETURN NEW;
END
$$;
CREATE TRIGGER user_memberships_guard BEFORE UPDATE OR DELETE ON platform.user_memberships FOR EACH ROW EXECUTE FUNCTION platform.user_memberships_guard();

-- Authentication resolves a subject BEFORE the tenant is known (same shape as api_key_auth_lookup, V1050). This SELECT-only policy exposes exactly
-- the one row whose subject equals a transaction-local setting, which only the authenticator sets, after verifying the token signature.
CREATE POLICY user_membership_auth_lookup ON platform.user_memberships AS PERMISSIVE FOR SELECT
    USING (subject_id = NULLIF(current_setting('app.identity_subject', true), ''));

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
