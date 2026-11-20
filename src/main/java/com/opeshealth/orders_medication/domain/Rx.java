package com.opeshealth.orders_medication.domain;

import java.time.Instant;
import java.util.List;

/**
 * Prescription order lifecycle (W1, D1014). Pure rules, no clinical value:
 * <pre>ordered -> pharmacist_verified -> partially_dispensed | dispensed        or cancelled; ordered -> rejected (back to the prescriber) -> ordered (amended)</pre>
 * A prescription is always linked to a consultation (encounter). Only the prescriber amends, only a pharmacist verifies, rejects, dispenses or accepts a return.
 */
public final class Rx {
    private Rx() {}

    public enum State { ORDERED, PHARMACIST_VERIFIED, PARTIALLY_DISPENSED, DISPENSED, CANCELLED, REJECTED;
        public String db() { return name().toLowerCase(); }
        public static State fromDb(String s) { return valueOf(s.toUpperCase()); }
        /** The prescriber may still change the order. */
        public boolean amendable() { return this == ORDERED || this == REJECTED; }
        /** Stock may be dispensed. */
        public boolean dispensable() { return this == PHARMACIST_VERIFIED || this == PARTIALLY_DISPENSED; }
        public boolean terminal() { return this == DISPENSED || this == CANCELLED; }
    }

    public enum Origin { NATIVE, LEGACY_PRESCRIPTIONS, LEGACY_MEDICATION_ORDERS;
        public String db() { return name().toLowerCase(); }
        public static Origin fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Line(int lineNo, String medicationId, String medicationName, String dosage, String frequency, int durationDays, int quantityOrdered, int quantityDispensed,
                       int quantityReturned, String instructions) {
        public Line {
            if (medicationId == null || medicationId.isBlank()) throw new RxValidationException("medicationId is required");
            if (medicationName == null || medicationName.isBlank()) throw new RxValidationException("medicationName is required");
            if (quantityOrdered <= 0) throw new RxValidationException("quantityOrdered must be greater than 0");
            if (durationDays < 0) throw new RxValidationException("durationDays must not be negative");
            if (quantityDispensed < 0 || quantityDispensed > quantityOrdered) throw new RxValidationException("quantityDispensed must be between 0 and quantityOrdered");
            if (quantityReturned < 0 || quantityReturned > quantityDispensed) throw new RxValidationException("quantityReturned must be between 0 and quantityDispensed");
            dosage = dosage == null ? "" : dosage;
            frequency = frequency == null ? "" : frequency;
            instructions = instructions == null ? "" : instructions;
        }

        /** What is still to be supplied. A return does not re-open the line: the order was fulfilled and the return is a stock and billing correction. */
        public int remaining() { return quantityOrdered - quantityDispensed; }
        public int returnable() { return quantityDispensed - quantityReturned; }
    }

    public record Order(String id, String facilityId, String patientId, String encounterId, State state, Origin origin, String prescriberId, String prescriberLicenceNumber, String signatureRef,
                        String verifiedBy, Instant verifiedAt, String rejectReason, String cancelReason, String legacyRef, Instant migratedAt, String createdBy, Instant createdAt, Instant updatedAt,
                        long version, List<Line> lines) {
        public Order {
            if (id == null || id.isBlank() || facilityId == null || facilityId.isBlank() || patientId == null || patientId.isBlank() || encounterId == null || encounterId.isBlank())
                throw new RxValidationException("id, facilityId, patientId and encounterId are required");
            if (lines == null) throw new RxValidationException("lines are required");
            if (lines.size() > 50) throw new RxValidationException("a prescription has at most 50 lines");
            lines = List.copyOf(lines);
        }

        public Order withLines(List<Line> next) {
            return new Order(id, facilityId, patientId, encounterId, state, origin, prescriberId, prescriberLicenceNumber, signatureRef, verifiedBy, verifiedAt, rejectReason, cancelReason,
                    legacyRef, migratedAt, createdBy, createdAt, updatedAt, version, next);
        }

        public Order with(State s, String verBy, Instant verAt, String rejReason, String canReason, Instant at) {
            return new Order(id, facilityId, patientId, encounterId, s, origin, prescriberId, prescriberLicenceNumber, signatureRef, verBy, verAt, rejReason, canReason,
                    legacyRef, migratedAt, createdBy, createdAt, at, version, lines);
        }

        /** The state after a dispensing or a return is recorded: dispensed when every line is fully supplied, otherwise partially dispensed. */
        public State stateAfterDispensing() {
            boolean any = lines.stream().anyMatch(l -> l.quantityDispensed() > 0);
            boolean all = lines.stream().allMatch(l -> l.remaining() == 0);
            return all ? State.DISPENSED : any ? State.PARTIALLY_DISPENSED : State.PHARMACIST_VERIFIED;
        }
    }

    public enum DispensingKind { DISPENSE, RETURN, VOID;
        public String db() { return name().toLowerCase(); }
        public static DispensingKind fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    /** One dispensing or return record. {@code quantity} is what was ACTUALLY supplied (or returned); {@code requested} what the pharmacist asked for. */
    public record Dispensing(String id, String orderId, int lineNo, String facilityId, DispensingKind kind, int quantity, int requested, String lotId, String stockRef, String billingRef,
                             String reason, String actor, Instant occurredAt) {}

    public static class RxValidationException extends RuntimeException {
        public RxValidationException(String m) { super(m); }
    }
}
