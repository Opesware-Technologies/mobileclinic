package com.opeshealth.platform.domain;

import java.util.List;
import java.util.Optional;

/**
 * W4 (D1101): which API routes belong to which trial-scope gate. Structure only (a route table), no clinical or commercial value. The first matching row wins;
 * a path with no row is not trial-gated. The gate endpoint itself ({@code /api/v1/platform/clinical-gates}) is never gated, so an admin can always turn a gate ON.
 */
public final class TrialScopeRoutes {
    private TrialScopeRoutes() {}

    private record Route(String prefix, String suffix, ClinicalGate gate) {}

    private static final List<Route> ROUTES = List.of(
            new Route("/api/v1/specialties/pregnancy-records", null, ClinicalGate.PREGNANCY_PROGRAMME),
            new Route("/api/v1/specialties/hiv-program-records", null, ClinicalGate.HIV_PROGRAMME),
            new Route("/api/v1/outpatient-clinical/migrations/remote-consults", null, ClinicalGate.REMOTE_CONSULTATIONS),
            new Route("/api/v1/domain-h", null, ClinicalGate.REMOTE_CONSULTATIONS),
            new Route("/api/v1/patient-engagement", null, ClinicalGate.MESSAGING),
            new Route("/api/v1/patient-access/portal", null, ClinicalGate.PATIENT_PORTAL_REAL_DATA),
            new Route("/api/v1/workforce/payslips", null, ClinicalGate.PAYROLL),
            new Route("/api/v1/research-ctms/licensing-agreements", "/signature", ClinicalGate.E_SIGNATURE),
            new Route("/api/v1/research-ctms", null, ClinicalGate.RESEARCH_DATA),
            new Route("/api/v1/governance/forms", null, ClinicalGate.CLINICAL_FORMS),
            new Route("/api/v1/governance/form-submissions", null, ClinicalGate.CLINICAL_FORMS),
            new Route("/api/v1/governance/terminology-concepts", null, ClinicalGate.CLINICAL_TERMINOLOGY),
            new Route("/api/v1/governance/terminology-imports", null, ClinicalGate.CLINICAL_TERMINOLOGY),
            new Route("/api/v1/governance/workflow-rules", null, ClinicalGate.WORKFLOW_RULES));

    /** The gate that guards this request path, if any. */
    public static Optional<ClinicalGate> gateFor(String path) {
        if (path == null) return Optional.empty();
        for (Route r : ROUTES) {
            if (matches(path, r.prefix) && (r.suffix == null || path.endsWith(r.suffix))) return Optional.of(r.gate);
        }
        return Optional.empty();
    }

    private static boolean matches(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }

    /** Role names that identify a patient-portal login (real patient data). */
    public static boolean isPatientPortalRole(String role) { return "patient".equals(role); }

    /** An API-key (partner) request carries the ApiKey scheme. */
    public static boolean isPartnerApiRequest(String authorizationHeader) {
        return authorizationHeader != null && authorizationHeader.regionMatches(true, 0, "ApiKey ", 0, 7);
    }
}
