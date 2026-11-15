-- Control plane: "create first tenant admin" (D330). Closes the owner-SQL gap between provisioning a tenant (V1070) and the first administrator being able to sign in
-- through the membership-enforced identity bridge (V1230): the application role cannot write ANOTHER tenant's user_memberships (RLS), so this is a SECURITY DEFINER
-- function owned by the NOLOGIN, NOBYPASSRLS control-plane role (V1070/V1072 pattern). It starts with platform.cp_guard() (fails closed without the verified
-- app.platform_actor, set by the application only after its platform_admin check) and does exactly one thing: insert ONE active membership whose login role is
-- 'admin' for a tenant that has NO active admin yet, plus the two append-only membership events. Nothing else is reachable through it.
--
-- status: 'created' | 'tenant_not_found' | 'has_admin' (the tenant already has an active admin) | 'subject_taken' (the identity already belongs to a tenant)
--       | 'unknown_facility' (a requested facility is not a facility of that tenant).

GRANT SELECT, INSERT ON platform.user_memberships TO opes_platform_admin;
GRANT SELECT, INSERT ON platform.user_membership_events TO opes_platform_admin;
CREATE POLICY platform_admin_memberships ON platform.user_memberships AS PERMISSIVE FOR ALL TO opes_platform_admin
    USING (current_user = 'opes_platform_admin') WITH CHECK (current_user = 'opes_platform_admin');
CREATE POLICY platform_admin_membership_events ON platform.user_membership_events AS PERMISSIVE FOR ALL TO opes_platform_admin
    USING (current_user = 'opes_platform_admin') WITH CHECK (current_user = 'opes_platform_admin');
GRANT SELECT ON platform.facilities TO opes_platform_admin;

CREATE FUNCTION platform.cp_create_first_admin(p_tenant text, p_subject text, p_display text, p_facilities text[], p_reason text, p_now timestamptz)
    RETURNS text
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); f text;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM platform.tenants t WHERE t.tenant_id = p_tenant) THEN RETURN 'tenant_not_found'; END IF;
    -- serialise concurrent bootstraps of the same tenant, then check
    PERFORM pg_advisory_xact_lock(hashtextextended('cp_first_admin:' || p_tenant, 0));
    IF EXISTS (SELECT 1 FROM platform.user_memberships m WHERE m.tenant_id = p_tenant AND m.status = 'active' AND 'admin' = ANY (m.login_roles)) THEN RETURN 'has_admin'; END IF;
    FOREACH f IN ARRAY p_facilities LOOP
        IF f <> '*' AND NOT EXISTS (SELECT 1 FROM platform.facilities x WHERE x.tenant_id = p_tenant AND x.facility_id = f) THEN RETURN 'unknown_facility'; END IF;
    END LOOP;
    IF EXISTS (SELECT 1 FROM platform.user_memberships m WHERE m.subject_id = p_subject) THEN RETURN 'subject_taken'; END IF;
    INSERT INTO platform.user_memberships (tenant_id, subject_id, display_name, status, facility_ids, login_roles, version, created_at, created_by, updated_at, updated_by)
    VALUES (p_tenant, p_subject, p_display, 'active', p_facilities, ARRAY['admin'], 1, p_now, a, p_now, a);
    INSERT INTO platform.user_membership_events (event_id, tenant_id, subject_id, action, detail, actor_id, reason, occurred_at)
    VALUES (gen_random_uuid(), p_tenant, p_subject, 'create', array_to_string(p_facilities, ','), a, p_reason, p_now),
           (gen_random_uuid(), p_tenant, p_subject, 'set_login_roles', 'admin', a, p_reason, p_now);
    RETURN 'created';
END
$$;

GRANT opes_platform_admin TO CURRENT_USER;
GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.cp_create_first_admin(text, text, text, text[], text, timestamptz) OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;
REVOKE ALL ON FUNCTION platform.cp_create_first_admin(text, text, text, text[], text, timestamptz) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.cp_create_first_admin(text, text, text, text[], text, timestamptz) TO opes_app;
