-- Pass 11a (D501, D502): per-tenant flags api.anatomic_pathology and api.procedure_diagnostics join the fixed flag-module list (default OFF; absent row = OFF).
CREATE OR REPLACE FUNCTION platform.cp_flag_modules() RETURNS text[] LANGUAGE sql IMMUTABLE SET search_path = pg_catalog AS $$
    SELECT ARRAY['patient_access', 'outpatient_clinical', 'orders_medication', 'diagnostics', 'inpatient_acute', 'specialties', 'public_health', 'patient_engagement',
                 'revenue_cycle', 'hospital_operations', 'workforce', 'governance', 'research_ctms', 'analytics_ai', 'platform_admin', 'keys', 'webhooks',
                 'anatomic_pathology', 'procedure_diagnostics']
$$;
