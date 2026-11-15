package com.opeshealth.platform.domain;

import java.util.List;

/** The fixed list of v1 modules whose per-tenant switch is the flag {@code api.<module>}. No other flag name is ever exposed or settable through the API. */
public final class ApiModules {
    public static final List<String> ALL = List.of(
            "patient_access", "outpatient_clinical", "orders_medication", "diagnostics", "inpatient_acute", "specialties",
            "public_health", "patient_engagement", "revenue_cycle", "hospital_operations", "workforce", "governance",
            "research_ctms", "analytics_ai", "platform_admin", "keys", "webhooks", "data_master",
            "clinical_media", "health_information_mgmt", "long_term_care", "anatomic_pathology", "procedure_diagnostics", "consent",
            "clinician_inbox", "ent", "ophthalmology", "dental", "oncology", "rehabilitation",
            "neurology", "cardiology", "nephrology", "behavioural_health", "blood_bank", "emergency",
            "theatre", "neonatal");

    private ApiModules() {}

    public static boolean isModule(String module) { return module != null && ALL.contains(module); }

    public static String flag(String module) { return "api." + module; }
}
