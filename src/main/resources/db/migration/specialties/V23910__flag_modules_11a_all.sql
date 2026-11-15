-- Pass 11a (D519): final combined per-tenant flag-module list for every 11a group: A (pathology, procedures, consent, inbox), C (ENT, eye,
-- dental, oncology), D (rehabilitation, neurology, cardiology, nephrology, behavioural health) and B (blood bank, emergency, theatre,
-- neonatal). The highest version of platform.cp_flag_modules() wins, so this one must list every module (order = ApiModules.ALL).
CREATE OR REPLACE FUNCTION platform.cp_flag_modules() RETURNS text[] LANGUAGE sql IMMUTABLE SET search_path = pg_catalog AS $$
    SELECT ARRAY['patient_access', 'outpatient_clinical', 'orders_medication', 'diagnostics', 'inpatient_acute', 'specialties', 'public_health', 'patient_engagement',
                 'revenue_cycle', 'hospital_operations', 'workforce', 'governance', 'research_ctms', 'analytics_ai', 'platform_admin', 'keys',
                 'webhooks', 'data_master', 'clinical_media', 'health_information_mgmt', 'long_term_care', 'anatomic_pathology', 'procedure_diagnostics', 'consent',
                 'clinician_inbox', 'ent', 'ophthalmology', 'dental', 'oncology', 'rehabilitation', 'neurology', 'cardiology',
                 'nephrology', 'behavioural_health', 'blood_bank', 'emergency', 'theatre', 'neonatal']
$$;
