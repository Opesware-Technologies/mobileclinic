-- D600: per-tenant flags api.<module> for the first four operational-register modules (64, 69, 72, 73; the other four follow in V1811) (default OFF = absent). The function lists ALL whitelisted modules
-- (it replaces V1072's), so a later migration that adds modules must repeat this list.
CREATE OR REPLACE FUNCTION platform.cp_flag_modules() RETURNS text[] LANGUAGE sql IMMUTABLE SET search_path = pg_catalog AS $$
    SELECT ARRAY['patient_access', 'outpatient_clinical', 'orders_medication', 'diagnostics', 'inpatient_acute', 'specialties', 'public_health', 'patient_engagement',
                 'revenue_cycle', 'hospital_operations', 'workforce', 'governance', 'research_ctms', 'analytics_ai', 'platform_admin', 'keys',
                 'webhooks', 'medical_waste', 'facility_preparedness', 'staff_learning', 'medical_education', 'data_master', 'clinical_media', 'health_information_mgmt',
                 'long_term_care', 'school_health', 'correctional_health', 'committees_policies', 'patient_relations', 'infection_control', 'medico_legal_roi', 'document_services',
                 'vigilance', 'analytics_bi']
$$;
