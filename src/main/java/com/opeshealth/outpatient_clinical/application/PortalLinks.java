package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.platform.domain.TenantContext;

/**
 * Port to the patient_access portal link (D421). Must be called INSIDE the tenant transaction: returns normally only when the caller holds role patient AND an
 * active link to the patient; otherwise it throws this module's NOT_FOUND (never FORBIDDEN, so another patient's id cannot be probed).
 */
public interface PortalLinks {
    void requireLinked(TenantContext ctx, String patientId);

    /** {@link #requireLinked} plus the facility where the patient is registered (null = tenant-wide registration). */
    String requireLinkedFacility(TenantContext ctx, String patientId);

    /** Fails closed: until the adapter is wired no patient record is reachable through the portal. */
    PortalLinks NONE = new PortalLinks() {
        public void requireLinked(TenantContext ctx, String patientId) { throw new IllegalStateException("portal links are not configured"); }
        public String requireLinkedFacility(TenantContext ctx, String patientId) { throw new IllegalStateException("portal links are not configured"); }
    };
}
