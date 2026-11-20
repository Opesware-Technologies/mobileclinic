package com.opeshealth.hospital_operations.application;

import com.opeshealth.platform.domain.TenantContext;

/** Port to orders_medication's PUBLIC stock API. Idempotent on {@code sourceKey}. */
public interface PharmacyPort {
    record Dispensed(String lotId, String name, String unit, int requested, int deducted, int missing, boolean replay) {}

    /**
     * Dispenses through a PHARMACIST-VERIFIED prescription order of the same consultation (W1, D1018); refused when there is none. {@code billingRef} is the key of the invoice line the caller
     * posts for the supplied quantity (recorded on the dispensing so the same quantity cannot be billed twice).
     */
    Dispensed dispenseVerified(TenantContext ctx, String facilityId, String encounterId, String medicationRef, int quantity, String sourceKey, String billingRef);

    /**
     * C-14: what is still to supply for this medication through the verified prescription orders of the consultation (dispensed on the pharmacist's confirm sheet); null when no such order exists.
     * A pharmacy worklist item is closed by hand only when this is 0.
     */
    default Integer remaining(TenantContext ctx, String encounterId, String medicationRef) { return null; }
}
