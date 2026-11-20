package com.opeshealth.patient_engagement.application;

import com.opeshealth.platform.domain.TenantContext;

/**
 * Port to the patient_access portal link (D421). Must be called INSIDE the tenant transaction: returns normally only when the caller holds role patient AND an
 * active link to the patient; otherwise it throws this module's NOT_FOUND (never FORBIDDEN for a foreign patient, so ids cannot be probed).
 */
public interface PortalLinks {
    void requireLinked(TenantContext ctx, String patientId);

    /** {@link #requireLinked} plus the facility where the patient is registered (null = tenant-wide registration). */
    String requireLinkedFacility(TenantContext ctx, String patientId);
}
