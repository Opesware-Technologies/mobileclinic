-- D650: the register modules (batch 11d) join the fixed list of api.<module> switches that platform_admin may set (default OFF, absent = OFF).
CREATE OR REPLACE FUNCTION platform.cp_flag_modules() RETURNS text[] LANGUAGE sql IMMUTABLE SET search_path = pg_catalog AS $$
    SELECT ARRAY['patient_access', 'outpatient_clinical', 'orders_medication', 'diagnostics', 'inpatient_acute', 'specialties', 'public_health', 'patient_engagement',
                 'revenue_cycle', 'hospital_operations', 'workforce', 'governance', 'research_ctms', 'analytics_ai', 'platform_admin', 'keys', 'webhooks',
                 'data_master', 'clinical_media', 'health_information_mgmt', 'long_term_care']
$$;
