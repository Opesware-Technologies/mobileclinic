package com.opeshealth.platform.domain;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Module 87: exact port of BR-023 ROLE_DEFAULT_PERMISSIONS (src/middleware/auth.ts:27-34). Pure and read-only; invents no permission or default. */
public final class PermissionMap {
    public static final Map<String, List<String>> ROLE_DEFAULT_PERMISSIONS = Map.of(
            "saas_admin", List.of("RESEARCH_DEID_EXPORT", "CLINICAL_PHI_EXPORT", "ROTATE_STUDY_SALT", "FHIR_INGEST"),
            "admin", List.of("RESEARCH_DEID_EXPORT", "CLINICAL_PHI_EXPORT", "FHIR_INGEST"),
            "clinician", List.of("RESEARCH_DEID_EXPORT"),
            "patient", List.of(),
            "fhir_partner", List.of("FHIR_INGEST"));

    private PermissionMap() {}

    /** Unknown roles hold no permission (TS: lookup of a missing key yields no entry). */
    public static List<String> permissionsOf(String role) { return ROLE_DEFAULT_PERMISSIONS.getOrDefault(role, List.of()); }

    public static boolean has(String role, String permission) { return permissionsOf(role).contains(permission); }

    public static Set<String> roles() { return ROLE_DEFAULT_PERMISSIONS.keySet(); }
}
