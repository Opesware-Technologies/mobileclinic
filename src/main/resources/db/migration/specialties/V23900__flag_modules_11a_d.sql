-- Pass 11a (D541): the five specialty clinic-forms modules get their own per-tenant switch api.<module> (default OFF), settable by the
-- platform administrator like every other v1 module. Same whitelist function as V1072, extended (order = ApiModules.ALL).
CREATE OR REPLACE FUNCTION platform.cp_flag_modules() RETURNS text[] LANGUAGE sql IMMUTABLE SET search_path = pg_catalog AS $$
    SELECT ARRAY['patient_access', 'outpatient_clinical', 'orders_medication', 'diagnostics', 'inpatient_acute', 'specialties', 'public_health', 'patient_engagement',
                 'revenue_cycle', 'hospital_operations', 'workforce', 'governance', 'research_ctms', 'analytics_ai', 'platform_admin', 'keys', 'webhooks',
                 'rehabilitation', 'neurology', 'cardiology', 'nephrology', 'behavioural_health']
$$;
