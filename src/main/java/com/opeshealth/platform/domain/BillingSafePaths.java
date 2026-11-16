package com.opeshealth.platform.domain;

import java.util.List;

/**
 * W4 (D1123): routes that a read-only billing standing NEVER blocks. This is a patient-safety and legal restriction, not a commercial term, so it lives in code (W5): care
 * modules (including registering a patient in an emergency and emergency broadcasts), the platform's own tenant administration (suspending a user must always work),
 * the control plane (the operator must be able to clear the standing), and the offline sync push (it uploads work already captured at the bedside). Reads are never blocked at all.
 */
public final class BillingSafePaths {
    private BillingSafePaths() {}

    private static final List<String> SAFE_PREFIXES = List.of(
            "/api/v1/outpatient-clinical", "/api/v1/inpatient-acute", "/api/v1/orders-medication", "/api/v1/diagnostics", "/api/v1/patient-access", "/api/v1/hospital-operations",
            "/api/v1/specialties", "/api/v1/clinical-media",
            "/api/v1/domain-a", "/api/v1/domain-b", "/api/v1/domain-c", "/api/v1/domain-d", "/api/v1/domain-e",
            "/api/v1/platform", "/api/v1/sync/push");

    public static boolean isSafe(String path) {
        if (path == null) return true;
        for (String p : SAFE_PREFIXES) if (path.equals(p) || path.startsWith(p + "/")) return true;
        return false;
    }

    public static boolean isWrite(String method) {
        return "POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method) || "DELETE".equals(method);
    }
}
