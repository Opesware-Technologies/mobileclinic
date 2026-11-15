-- Pass 11a (D505): per-tenant flag api.clinician_inbox joins the fixed flag-module list (default OFF; absent row = OFF).
-- The highest version of this function wins, so the list is the FULL union of main (incl. V1798 register modules) and group A.
CREATE OR REPLACE FUNCTION platform.cp_flag_modules() RETURNS text[] LANGUAGE sql IMMUTABLE SET search_path = pg_catalog AS $$
    SELECT ARRAY['patient_access', 'outpatient_clinical', 'orders_medication', 'diagnostics', 'inpatient_acute', 'specialties', 'public_health', 'patient_engagement',
                 'revenue_cycle', 'hospital_operations', 'workforce', 'governance', 'research_ctms', 'analytics_ai', 'platform_admin', 'keys', 'webhooks',
                 'data_master', 'clinical_media', 'health_information_mgmt', 'long_term_care',
                 'anatomic_pathology', 'procedure_diagnostics', 'consent', 'clinician_inbox']
$$;
