-- Flag whitelist: platform.cp_flag_modules() must equal ApiModules.ALL (asserted by TenantFlagAdminTest). FULL list repeated (V60443 plus care_plans, default OFF); earlier migrations are never edited. If another branch adds a module flag, the later migration must repeat the union of both.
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
                 'visitor_security', 'ai_services', 'platform_subscription', 'biomedical_equipment', 'inventory_procurement', 'interop_partners', 'quality_incidents', 'clinical_comms',
                 'ctms_studies', 'secure_comms', 'integration_gateway', 'general_ledger', 'retention_policy', 'partner_ecosystem', 'e_signature', 'access_review',
                 'emar', 'referrals', 'credit_notes', 'claims_register', 'disease_surveillance', 'malaria_register', 'ncd_register', 'video_consultation',
                 'clinical_photography', 'provider_adapters', 'device_interop', 'export_jobs', 'mobile_practitioner', 'care_plans']::text[];
$$;
