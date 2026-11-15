-- D520: V31010 is restored byte-for-byte to the version first merged to main (#143) and is never edited again (fix forward).
-- This migration re-declares the FULL current flag-module union (= ApiModules.ALL, asserted by TenantFlagAdminTest). The highest version wins:
-- a later batch that adds modules must add a NEW higher migration listing the whole union, never edit this or any applied file.
CREATE OR REPLACE FUNCTION platform.cp_flag_modules() RETURNS text[] LANGUAGE sql IMMUTABLE SET search_path = pg_catalog AS $$
    SELECT ARRAY['patient_access', 'outpatient_clinical', 'orders_medication', 'diagnostics', 'inpatient_acute', 'specialties', 'public_health', 'patient_engagement',
                 'revenue_cycle', 'hospital_operations', 'workforce', 'governance', 'research_ctms', 'analytics_ai', 'platform_admin', 'keys',
                 'webhooks', 'medical_waste', 'facility_preparedness', 'staff_learning', 'medical_education', 'data_master', 'clinical_media', 'health_information_mgmt',
                 'long_term_care', 'school_health', 'correctional_health', 'committees_policies', 'patient_relations', 'infection_control', 'medico_legal_roi', 'document_services',
                 'vigilance', 'analytics_bi', 'linen_laundry', 'housekeeping', 'cssd', 'budgeting_treasury_assets', 'charity_donor_grants', 'clinical_coding_cdi',
                 'contact_centre', 'chw_mobile', 'immunisation_cold_chain', 'dermatology_wound_care', 'sports_pain_integrative', 'occupational_health', 'fertility_ivf', 'forensic_medico_legal',
                 'transplant_management', 'clinical_nutrition', 'home_health_palliative', 'dietary_food_services', 'anatomic_pathology', 'procedure_diagnostics', 'consent', 'clinician_inbox',
                 'ent', 'ophthalmology', 'dental', 'oncology', 'rehabilitation', 'neurology', 'cardiology', 'nephrology',
                 'behavioural_health', 'blood_bank', 'emergency', 'theatre', 'neonatal', 'patient_transport', 'ambulance_fleet', 'mortuary',
                 'visitor_security']
$$;
