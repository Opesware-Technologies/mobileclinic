-- Workspaces (feat/workspaces, owner decisions D1-D15, services-based approach): each facility gets a facility TYPE and a set of enabled SERVICES.
-- Services ONLY drive what the apps SHOW (navigation, home sections, tabs). Nothing here blocks an API call: module flags and RBAC stay the
-- enforcement. Turning a service off hides it and deletes nothing.
--   * facility_type: nullable (NULL = not set; the workspace treats it as 'hospital'); 'diagnostic_centre' is new (D1 = laboratory + imaging).
--   * services: the OPTIONAL services enabled at this facility (the common services - staff/HR/payroll/shifts, billing, Health Chats, settings,
--     reports, notifications, profile, patient directory - are always on and never stored). NULL = never configured = every service (safe: nothing hidden).
--   * version: optimistic concurrency for PUT /platform/facilities/{id}/services (If-Match).
-- Backfill: every EXISTING facility gets its type from the tenant category / name (same rules as the web's facilityTypeOfTenant, src/platform/facilityTypes.ts)
-- and ALL services, so nothing disappears for anyone live.
ALTER TABLE platform.facilities
    ADD COLUMN facility_type        varchar(30),
    ADD COLUMN services             text[],
    ADD COLUMN version              bigint       NOT NULL DEFAULT 1,
    ADD COLUMN services_updated_at  timestamptz,
    ADD COLUMN services_updated_by  varchar(120);
ALTER TABLE platform.facilities ADD CONSTRAINT facilities_facility_type_check
    CHECK (facility_type IS NULL OR facility_type IN ('hospital', 'health_centre', 'clinic', 'pharmacy', 'laboratory', 'imaging_centre', 'diagnostic_centre'));
ALTER TABLE platform.facilities ADD CONSTRAINT facilities_services_check
    CHECK (services IS NULL OR services <@ ARRAY['consultation', 'triage', 'emergency', 'pharmacy_dispensing', 'laboratory', 'imaging', 'inpatient', 'theatre',
                                                  'maternity', 'immunisation', 'care_plans', 'telehealth', 'community_outreach']::text[]);

-- The application may change ONLY the workspace columns (the facility's identity stays control-plane owned). Rows stay tenant-isolated by the
-- existing forced tenant_isolation policy (V1001).
GRANT UPDATE (facility_type, services, version, services_updated_at, services_updated_by) ON platform.facilities TO opes_app;

-- Pure mapping, tenant category / name -> facility type (mirrors facilityTypeOfTenant; 'Diagnostic Centre' is new).
CREATE FUNCTION platform.facility_type_of_category(p_category text, p_name text) RETURNS text
    LANGUAGE sql IMMUTABLE SET search_path = pg_catalog AS $$
    SELECT CASE
        WHEN coalesce(p_category, '') ~* 'pharmac' THEN 'pharmacy'
        WHEN coalesce(p_category, '') ~* 'diagnostic' THEN 'diagnostic_centre'
        WHEN coalesce(p_category, '') ~* '(imaging|imagerie)' THEN 'imaging_centre'
        WHEN coalesce(p_category, '') ~* 'laborato' THEN 'laboratory'
        WHEN coalesce(p_category, '') ~* '^clinic$' THEN 'clinic'
        WHEN (coalesce(p_category, '') || ' ' || coalesce(p_name, '')) ~* '(\mCSI\M|\mCMA\M|health centre|centre de santé)' THEN 'health_centre'
        ELSE 'hospital' END
$$;
REVOKE ALL ON FUNCTION platform.facility_type_of_category(text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.facility_type_of_category(text, text) TO opes_app, opes_platform_admin;

-- Backfill. cp_tenant_profiles is readable only AS opes_platform_admin and facilities is tenant-forced (the owner is bound too), so: read the categories
-- with FORCE lifted for this transaction only, then update facilities per tenant with app.tenant_id set (V60580 pattern). FORCE is restored before commit.
DO $$
DECLARE t record; cats jsonb;
BEGIN
    ALTER TABLE platform.cp_tenant_profiles NO FORCE ROW LEVEL SECURITY;
    SELECT coalesce(jsonb_object_agg(tenant_id, category), '{}'::jsonb) INTO cats FROM platform.cp_tenant_profiles;
    ALTER TABLE platform.cp_tenant_profiles FORCE ROW LEVEL SECURITY;
    FOR t IN SELECT tenant_id, display_name FROM platform.tenants LOOP
        PERFORM set_config('app.tenant_id', t.tenant_id, true);
        UPDATE platform.facilities
           SET facility_type = platform.facility_type_of_category(cats ->> t.tenant_id, t.display_name),
               services = ARRAY['consultation', 'triage', 'emergency', 'pharmacy_dispensing', 'laboratory', 'imaging', 'inpatient', 'theatre',
                                'maternity', 'immunisation', 'care_plans', 'telehealth', 'community_outreach']::text[]
         WHERE tenant_id = t.tenant_id AND facility_type IS NULL;
    END LOOP;
    PERFORM set_config('app.tenant_id', '', true);
END $$;
