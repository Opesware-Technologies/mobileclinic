-- Owner decision (2026-11-18, "use industry standards"): the cross-tenant master-record counts (V57000) exclude demo/sandbox tenants
-- (platform.tenants.is_demo), so seeded demo data never inflates operational statistics. Same signature, owner, grants and fail-closed guard as V57000;
-- small-cell suppression is applied by the service (minimum cell size from configuration, unset = refused).
CREATE OR REPLACE FUNCTION platform.cp_master_record_counts(p_tenant text, p_facility text)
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
    JOIN platform.tenants tn ON tn.tenant_id::text = x.t AND NOT tn.is_demo
    WHERE (p_tenant IS NULL OR x.t = p_tenant) AND (p_facility IS NULL OR x.f = p_facility)
    GROUP BY x.t, x.f, x.k
    ORDER BY x.t, x.f NULLS FIRST, x.k;
END
$$;
REVOKE ALL ON FUNCTION platform.cp_master_record_counts(text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.cp_master_record_counts(text, text) TO opes_app;
