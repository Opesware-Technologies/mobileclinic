-- D602: per-tenant flags api.<module> for the second four operational-register modules (66, 67, 65, 68), default OFF (absent). Replaces V1810's function with the
-- full list (it lists ALL whitelisted modules; any later migration that adds modules must repeat this whole list).
CREATE OR REPLACE FUNCTION platform.cp_flag_modules() RETURNS text[] LANGUAGE sql IMMUTABLE SET search_path = pg_catalog AS $$
    SELECT ARRAY['patient_access', 'outpatient_clinical', 'orders_medication', 'diagnostics', 'inpatient_acute', 'specialties', 'public_health', 'patient_engagement',
                 'revenue_cycle', 'hospital_operations', 'workforce', 'governance', 'research_ctms', 'analytics_ai', 'platform_admin', 'keys', 'webhooks',
                 'medical_waste', 'facility_preparedness', 'staff_learning', 'medical_education',
                 'patient_transport', 'ambulance_fleet', 'mortuary', 'visitor_security']
$$;
