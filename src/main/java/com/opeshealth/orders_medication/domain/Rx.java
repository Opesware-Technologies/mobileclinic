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

    /** EXTERNAL (pharmacy audit): a prescription written outside the facility and entered by a pharmacist; it has no consultation and goes through the normal verify -> dispense flow. */
    public enum Origin { NATIVE, LEGACY_PRESCRIPTIONS, LEGACY_MEDICATION_ORDERS, EXTERNAL;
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

    /** Patient id prefix of an external prescription for a walk-in (no patient record): {@code walk-in:} + the order id. */
    public static final String WALK_IN_PREFIX = "walk-in:";
    /** Encounter id of an external prescription (no consultation): {@code external:} + the order id. */
    public static final String EXTERNAL_ENCOUNTER_PREFIX = "external:";

    /** What an external (paper) prescription says about its writer and, for a walk-in, the patient's name as written. {@code prescriberLicenceNumber} is on the order. */
    public record External(String prescriberName, String prescriberFacility, java.time.LocalDate prescriptionDate, String walkInName) {}

    public record Order(String id, String facilityId, String patientId, String encounterId, State state, Origin origin, String prescriberId, String prescriberLicenceNumber, String signatureRef,
                        String verifiedBy, Instant verifiedAt, String rejectReason, String cancelReason, String legacyRef, Instant migratedAt, String createdBy, Instant createdAt, Instant updatedAt,
                        long version, List<Line> lines, External external) {
        public Order {
            if (id == null || id.isBlank() || facilityId == null || facilityId.isBlank() || patientId == null || patientId.isBlank() || encounterId == null || encounterId.isBlank())
                throw new RxValidationException("id, facilityId, patientId and encounterId are required");
            if (lines == null) throw new RxValidationException("lines are required");
            if (lines.size() > 50) throw new RxValidationException("a prescription has at most 50 lines");
            if ((origin == Origin.EXTERNAL) != (external != null)) throw new RxValidationException("an external prescription (and only one) carries its prescriber details");
            lines = List.copyOf(lines);
        }

        /** An order of the consultation-linked kinds (no external details). */
        public Order(String id, String facilityId, String patientId, String encounterId, State state, Origin origin, String prescriberId, String prescriberLicenceNumber, String signatureRef,
                     String verifiedBy, Instant verifiedAt, String rejectReason, String cancelReason, String legacyRef, Instant migratedAt, String createdBy, Instant createdAt, Instant updatedAt,
                     long version, List<Line> lines) {
            this(id, facilityId, patientId, encounterId, state, origin, prescriberId, prescriberLicenceNumber, signatureRef, verifiedBy, verifiedAt, rejectReason, cancelReason, legacyRef, migratedAt,
                    createdBy, createdAt, updatedAt, version, lines, null);
        }

        /** True for a walk-in on an external prescription (no patient record). */
        public boolean walkIn() { return patientId.startsWith(WALK_IN_PREFIX); }

        public Order withLines(List<Line> next) {
            return new Order(id, facilityId, patientId, encounterId, state, origin, prescriberId, prescriberLicenceNumber, signatureRef, verifiedBy, verifiedAt, rejectReason, cancelReason,
                    legacyRef, migratedAt, createdBy, createdAt, updatedAt, version, next, external);
        }

        public Order with(State s, String verBy, Instant verAt, String rejReason, String canReason, Instant at) {
            return new Order(id, facilityId, patientId, encounterId, s, origin, prescriberId, prescriberLicenceNumber, signatureRef, verBy, verAt, rejReason, canReason,
                    legacyRef, migratedAt, createdBy, createdAt, at, version, lines, external);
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
