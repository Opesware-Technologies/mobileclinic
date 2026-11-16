package com.opeshealth.orders_medication.application;

import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Optional;

/** Ports of the prescription lifecycle to other modules' PUBLIC application APIs (never their tables). */
public final class RxPorts {
    private RxPorts() {}

    /** The consultation a prescription is linked to. Facility access is enforced by the adapter. */
    public interface Consultations {
        record Consultation(String id, String facilityId, String patientId) {}

        Optional<Consultation> find(TenantContext ctx, String encounterId);
    }

    /** The invoice line for the quantity actually supplied. Idempotent on {@code sourceKey} (the double-billing guard). */
    public interface Billing {
        record Posted(String invoiceId, boolean unpriced, boolean duplicate) {}

        Posted post(TenantContext ctx, String patientId, List<String> refs, String description, int quantity, String sourceKey);
    }
}
