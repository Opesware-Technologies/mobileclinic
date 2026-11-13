package com.opeshealth.research_ctms.domain;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Authorization policy for research exports. Permission matrix is a faithful port of Express ROLE_DEFAULT_PERMISSIONS.
 * Rules (fixed decisions): clinician/admin are limited to their own tenant (RLS); identified export needs
 * CLINICAL_PHI_EXPORT plus a valid step-up MFA token; cross-facility de-identified export needs a research role and
 * only includes facilities whose licensing consentStatus is 'active'. Every export must be audit-logged by the caller.
 */
public final class ResearchExportPolicy {

    public static final String RESEARCH_DEID_EXPORT = "RESEARCH_DEID_EXPORT";
    public static final String CLINICAL_PHI_EXPORT = "CLINICAL_PHI_EXPORT";
    public static final String ROTATE_STUDY_SALT = "ROTATE_STUDY_SALT";
    public static final String FHIR_INGEST = "FHIR_INGEST";

    private static final Map<String, Set<String>> ROLE_PERMISSIONS = Map.of(
            "saas_admin", Set.of(RESEARCH_DEID_EXPORT, CLINICAL_PHI_EXPORT, ROTATE_STUDY_SALT, FHIR_INGEST),
            "admin", Set.of(RESEARCH_DEID_EXPORT, CLINICAL_PHI_EXPORT, FHIR_INGEST),
            "clinician", Set.of(RESEARCH_DEID_EXPORT),
            "patient", Set.of(),
            "fhir_partner", Set.of(FHIR_INGEST),
            "research_officer", Set.of(RESEARCH_DEID_EXPORT));

    private static final Set<String> RESEARCH_ROLES = Set.of("saas_admin", "research_officer");

    public enum Decision { ALLOW, FORBIDDEN, STEP_UP_REQUIRED }

    private ResearchExportPolicy() {}

    public static boolean hasPermission(Set<String> roles, String permission) {
        return roles.stream().anyMatch(r -> ROLE_PERMISSIONS.getOrDefault(r, Set.of()).contains(permission));
    }

    public static Decision decideDeidentified(Set<String> roles) {
        return hasPermission(roles, RESEARCH_DEID_EXPORT) ? Decision.ALLOW : Decision.FORBIDDEN;
    }

    public static Decision decideIdentified(Set<String> roles, boolean stepUpValid) {
        if (!hasPermission(roles, CLINICAL_PHI_EXPORT)) return Decision.FORBIDDEN;
        return stepUpValid ? Decision.ALLOW : Decision.STEP_UP_REQUIRED;
    }

    public static boolean mayRotateSalt(Set<String> roles) {
        return hasPermission(roles, ROTATE_STUDY_SALT);
    }

    public static boolean mayExportCrossFacility(Set<String> roles) {
        return roles.stream().anyMatch(RESEARCH_ROLES::contains) && hasPermission(roles, RESEARCH_DEID_EXPORT);
    }

    /** Only facilities with consentStatus == active may feed a cross-facility export. */
    public static List<String> eligibleFacilities(Map<String, String> consentStatusByFacility) {
        return consentStatusByFacility.entrySet().stream()
                .filter(e -> "active".equals(e.getValue())).map(Map.Entry::getKey).sorted().toList();
    }
}
