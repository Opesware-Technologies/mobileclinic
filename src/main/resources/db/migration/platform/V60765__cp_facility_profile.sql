-- Control plane: set the type and services of a facility being provisioned (onboarding). Same narrow-role pattern as V1070/V1231: SECURITY DEFINER,
-- owned by the NOLOGIN NOBYPASSRLS opes_platform_admin, starts with cp_guard() (fails closed without the verified app.platform_actor), and touches only the
-- workspace columns of ONE facility. p_services NULL = the type's defaults (platform.workspace_profile). Returns the services stored, or NULL when the
-- facility does not exist.
GRANT UPDATE (facility_type, services, version, services_updated_at, services_updated_by) ON platform.facilities TO opes_platform_admin;
CREATE POLICY platform_admin_registry_profile ON platform.facilities AS PERMISSIVE FOR UPDATE TO opes_platform_admin
    USING (current_user = 'opes_platform_admin') WITH CHECK (current_user = 'opes_platform_admin');

CREATE FUNCTION platform.cp_set_facility_profile(p_tenant text, p_facility text, p_type text, p_services text[], p_now timestamptz) RETURNS text[]
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); s text[];
BEGIN
    s := p_services;
    IF s IS NULL THEN SELECT w.default_services INTO s FROM platform.workspace_profile w WHERE w.facility_type = p_type; END IF;
    IF s IS NULL THEN RAISE EXCEPTION 'unknown facility type' USING ERRCODE = 'P0001'; END IF;
    UPDATE platform.facilities SET facility_type = p_type, services = s, version = version + 1, services_updated_at = p_now, services_updated_by = a
     WHERE tenant_id = p_tenant AND facility_id = p_facility;
    IF NOT FOUND THEN RETURN NULL; END IF;
    RETURN s;
END
$$;

GRANT opes_platform_admin TO CURRENT_USER;
GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.cp_set_facility_profile(text, text, text, text[], timestamptz) OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;
REVOKE ALL ON FUNCTION platform.cp_set_facility_profile(text, text, text, text[], timestamptz) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.cp_set_facility_profile(text, text, text, text[], timestamptz) TO opes_app;
