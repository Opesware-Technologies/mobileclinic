-- Platform flag administration (D201): lets a verified platform_admin set/clear a tenant's api.<module> flag WITHOUT giving opes_app any write
-- on platform.tenant_feature_flags (it keeps SELECT only, V1003). V1004/V1070 pattern: SECURITY DEFINER functions owned by the NOLOGIN, NOBYPASSRLS
-- role opes_platform_admin; each starts with platform.cp_guard() (fails closed without the verified app.platform_actor). The role gets a policy on the
-- flags table that matches only while running AS that role. Only the fixed module list may be written (checked here again, not only in Java).

GRANT SELECT, INSERT, UPDATE, DELETE ON platform.tenant_feature_flags TO opes_platform_admin;
CREATE POLICY platform_admin_flags ON platform.tenant_feature_flags AS PERMISSIVE FOR ALL TO opes_platform_admin
    USING (current_user = 'opes_platform_admin') WITH CHECK (current_user = 'opes_platform_admin');

CREATE FUNCTION platform.cp_flag_modules() RETURNS text[] LANGUAGE sql IMMUTABLE SET search_path = pg_catalog AS $$
    SELECT ARRAY['patient_access', 'outpatient_clinical', 'orders_medication', 'diagnostics', 'inpatient_acute', 'specialties', 'public_health', 'patient_engagement',
                 'revenue_cycle', 'hospital_operations', 'workforce', 'governance', 'research_ctms', 'analytics_ai', 'platform_admin', 'keys', 'webhooks']
$$;

-- p_enabled NULL clears the flag (row removed, absent = OFF). found=false when the tenant does not exist.
CREATE FUNCTION platform.cp_set_tenant_flag(p_tenant text, p_module text, p_enabled boolean)
    RETURNS TABLE (found boolean, old_explicit boolean, old_enabled boolean, new_explicit boolean, new_enabled boolean)
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); oe boolean; ov boolean;
BEGIN
    IF p_module IS NULL OR NOT (p_module = ANY (platform.cp_flag_modules())) THEN RAISE EXCEPTION 'flag module not allowed' USING ERRCODE = '22023'; END IF;
    IF NOT EXISTS (SELECT 1 FROM platform.tenants t WHERE t.tenant_id = p_tenant) THEN
        RETURN QUERY SELECT false, false, false, false, false;
        RETURN;
    END IF;
    SELECT true, f.enabled INTO oe, ov FROM platform.tenant_feature_flags f WHERE f.tenant_id = p_tenant AND f.flag = 'api.' || p_module FOR UPDATE;
    oe := COALESCE(oe, false);
    ov := COALESCE(ov, false);
    IF p_enabled IS NULL THEN
        DELETE FROM platform.tenant_feature_flags WHERE tenant_id = p_tenant AND flag = 'api.' || p_module;
    ELSE
        INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled, updated_at) VALUES (p_tenant, 'api.' || p_module, p_enabled, now())
        ON CONFLICT (tenant_id, flag) DO UPDATE SET enabled = EXCLUDED.enabled, updated_at = now();
    END IF;
    RETURN QUERY SELECT true, oe, ov, p_enabled IS NOT NULL, COALESCE(p_enabled, false);
END
$$;

-- All whitelisted flags of one tenant (never any other flag name); no row when the tenant does not exist.
CREATE FUNCTION platform.cp_get_tenant_flags(p_tenant text) RETURNS TABLE (module text, enabled boolean, explicit boolean)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    IF NOT EXISTS (SELECT 1 FROM platform.tenants t WHERE t.tenant_id = p_tenant) THEN RETURN; END IF;
    RETURN QUERY
    SELECT m.module::text, COALESCE(f.enabled, false), f.flag IS NOT NULL
    FROM unnest(platform.cp_flag_modules()) WITH ORDINALITY AS m(module, ord)
    LEFT JOIN platform.tenant_feature_flags f ON f.tenant_id = p_tenant AND f.flag = 'api.' || m.module
    ORDER BY m.ord;
END
$$;

GRANT opes_platform_admin TO CURRENT_USER;
GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.cp_flag_modules() OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_set_tenant_flag(text, text, boolean) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_get_tenant_flags(text) OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;

REVOKE ALL ON FUNCTION platform.cp_flag_modules() FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_set_tenant_flag(text, text, boolean) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_get_tenant_flags(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.cp_flag_modules() TO opes_platform_admin;
GRANT EXECUTE ON FUNCTION platform.cp_set_tenant_flag(text, text, boolean) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_get_tenant_flags(text) TO opes_app;
