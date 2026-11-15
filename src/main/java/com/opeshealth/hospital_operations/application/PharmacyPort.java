package com.opeshealth.hospital_operations.application;

import com.opeshealth.platform.domain.TenantContext;

/** Port to orders_medication's PUBLIC stock API. Idempotent on {@code sourceKey}. */
public interface PharmacyPort {
    record Dispensed(String lotId, String name, String unit, int requested, int deducted, int missing, boolean replay) {}

    Dispensed dispense(TenantContext ctx, String facilityId, String medicationRef, int quantity, String sourceKey);
}
