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

        /** C-14: the clinic tariff unit price (XAF) a charge for these refs would use; empty = unpriced (never guessed). */
        default Optional<Long> unitPrice(TenantContext ctx, List<String> refs) { return Optional.empty(); }

        record Reversed(String invoiceId, long amount, boolean replay) {}

        /** C-14: reverses the charge posted under {@code sourceKey}, in the caller's transaction; refused when the invoice can no longer change. */
        default Reversed reverse(TenantContext ctx, String sourceKey, String reversalKey, String reason) {
            throw new StockException(StockException.Kind.NOT_CONFIGURED, "billing reversal is not available");
        }
    }

    /** C-14: who the patient is for the pharmacist's verification banner (identity, age, allergies as recorded). Facility access is enforced by the adapter. */
    public interface Patients {
        /** {@code weightKg} null = no weight on the platform record (never estimated). {@code allergiesRecorded} false = nobody recorded allergies, which is not "no known allergies". */
        record PatientBanner(String patientId, String fullName, Integer ageYears, String sex, String mrn, List<String> allergies, boolean allergiesRecorded, Double weightKg) {}

        Optional<PatientBanner> find(TenantContext ctx, String patientId);
    }
}
