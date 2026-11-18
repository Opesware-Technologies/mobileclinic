-- Lives in its own folder (not platform/) because it reads five clinical module schemas: platform-only migrations (tests, tools) must not depend on them.
-- Facility admin parity (TypeScript getOmniscientMasterRecords): the platform administrator's cross-tenant observatory, reduced to AGGREGATE COUNTS.
-- Tenant isolation is NOT weakened: opes_app gets no cross-tenant SELECT. The read happens only inside one SECURITY DEFINER function owned by
-- opes_platform_admin (V1770 pattern), which fails closed without app.platform_actor (cp_guard) and returns tenant, facility, kind and a count only
-- (no id, name, jsonb or any clinical content). The service writes a CLINICAL_ACCESS platform-audit entry per call, in the same transaction.
-- The definer role needs USAGE on the five module schemas to resolve the tables (it had it on platform only, V1070). USAGE alone exposes no row:
-- the role is NOLOGIN, NOBYPASSRLS and holds SELECT on exactly these five tables, readable only while running AS that role (policy below).
GRANT USAGE ON SCHEMA patient_access, outpatient_clinical, orders_medication, diagnostics, inpatient_acute TO opes_platform_admin;
GRANT SELECT ON patient_access.patient, outpatient_clinical.encounter, orders_medication.prescriptions, diagnostics.lab_order, inpatient_acute.admission TO opes_platform_admin;
CREATE POLICY platform_admin_counts_read ON patient_access.patient AS PERMISSIVE FOR SELECT TO opes_platform_admin USING (current_user = 'opes_platform_admin');
CREATE POLICY platform_admin_counts_read ON outpatient_clinical.encounter AS PERMISSIVE FOR SELECT TO opes_platform_admin USING (current_user = 'opes_platform_admin');
CREATE POLICY platform_admin_counts_read ON orders_medication.prescriptions AS PERMISSIVE FOR SELECT TO opes_platform_admin USING (current_user = 'opes_platform_admin');
CREATE POLICY platform_admin_counts_read ON diagnostics.lab_order AS PERMISSIVE FOR SELECT TO opes_platform_admin USING (current_user = 'opes_platform_admin');
CREATE POLICY platform_admin_counts_read ON inpatient_acute.admission AS PERMISSIVE FOR SELECT TO opes_platform_admin USING (current_user = 'opes_platform_admin');

-- p_tenant NULL = every tenant; p_facility only with a tenant (the caller enforces it too).
CREATE FUNCTION platform.cp_master_record_counts(p_tenant text, p_facility text)
    RETURNS TABLE (tenant_id text, facility_id text, kind text, n bigint)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    IF p_facility IS NOT NULL AND p_tenant IS NULL THEN RAISE EXCEPTION 'facility filter needs a tenant' USING ERRCODE = '22023'; END IF;
    RETURN QUERY
    SELECT x.t, x.f, x.k, count(*)::bigint FROM (
        SELECT a.tenant_id::text t, a.facility_id::text f, 'patients'::text k FROM patient_access.patient a WHERE a.archived_at IS NULL
        UNION ALL SELECT b.tenant_id::text, b.facility_id::text, 'encounters'::text FROM outpatient_clinical.encounter b
        UNION ALL SELECT c.tenant_id::text, c.facility_id::text, 'prescriptions'::text FROM orders_medication.prescriptions c
        UNION ALL SELECT d.tenant_id::text, d.facility_id::text, 'lab_orders'::text FROM diagnostics.lab_order d
        UNION ALL SELECT e.tenant_id::text, e.facility_id::text, 'admissions'::text FROM inpatient_acute.admission e
    ) x
    WHERE (p_tenant IS NULL OR x.t = p_tenant) AND (p_facility IS NULL OR x.f = p_facility)
    GROUP BY x.t, x.f, x.k
    ORDER BY x.t, x.f NULLS FIRST, x.k;
END
$$;

GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.cp_master_record_counts(text, text) OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;
REVOKE ALL ON FUNCTION platform.cp_master_record_counts(text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.cp_master_record_counts(text, text) TO opes_app;
