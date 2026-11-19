package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.domain.TenantContext;

/**
 * Port to the patient_access portal link (D421). Must be called INSIDE the tenant transaction: returns normally only when the caller holds role patient AND an
 * active link to the patient; otherwise it throws this module's NOT_FOUND (never FORBIDDEN for a foreign patient, so ids cannot be probed).
 */
public interface PortalLinks {
    void requireLinked(TenantContext ctx, String patientId);

    /** S-07: the linked patient's registered phone (the only payer number accepted for portal mobile money while no OTP provider exists). Same 404 rules. */
    default java.util.Optional<String> registeredPhone(TenantContext ctx, String patientId) { return java.util.Optional.empty(); }
}
