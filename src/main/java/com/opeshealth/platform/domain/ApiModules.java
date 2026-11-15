package com.opeshealth.platform.domain;

import java.util.List;

/** The fixed list of v1 modules whose per-tenant switch is the flag {@code api.<module>}. No other flag name is ever exposed or settable through the API. */
public final class ApiModules {
    public static final List<String> ALL = List.of("patient_access", "outpatient_clinical", "orders_medication", "diagnostics",
            "inpatient_acute", "specialties", "public_health", "patient_engagement",
            "revenue_cycle", "hospital_operations", "workforce", "governance",
            "research_ctms", "analytics_ai", "platform_admin", "keys",
            "webhooks", "medical_waste", "facility_preparedness", "staff_learning",
            "medical_education", "data_master", "clinical_media", "health_information_mgmt",
            "long_term_care", "school_health", "correctional_health", "committees_policies",
            "patient_relations", "infection_control", "medico_legal_roi", "document_services",
            "vigilance", "analytics_bi", "linen_laundry", "housekeeping",
            "cssd", "budgeting_treasury_assets");

    private ApiModules() {}

    public static boolean isModule(String module) { return module != null && ALL.contains(module); }

    public static String flag(String module) { return "api." + module; }
}
