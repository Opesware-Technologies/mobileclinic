package com.opeshealth.orders_medication.domain;

import java.time.Instant;

/** A prescribed quantity the system could not deduct (insufficient stock, unknown lot, other facility's lot): kept for the pharmacist instead of being silently clamped. */
public record Shortfall(String id, String facilityId, String lotId, String medicationRef, String reference, int requested, int deducted, int missing, String reason, Status status,
                        String resolution, String resolvedBy, Instant resolvedAt, Instant createdAt,
                        ResolutionType resolutionType, String resolutionRef, Integer resolutionQuantity, String resolutionLotId) {
    /** Typed resolutions (owner answers Q-C9). A note alone is not one. */
    public enum ResolutionType { VERIFIED_RECEIPT, APPROVED_SUBSTITUTION_WITH_REVISED_ORDER, TRANSFER, UNFULFILLED_CANCELLED;
        public String db() { return name().toLowerCase(); }
        public static ResolutionType fromDb(String s) { return valueOf(s.toUpperCase()); }
        /** Receipts and transfers create stock on the ledger; the other two carry a reference instead. */
        public boolean createsStock() { return this == VERIFIED_RECEIPT || this == TRANSFER; }
    }

    /** A shortfall as recorded (no typed resolution yet). */
    public Shortfall(String id, String facilityId, String lotId, String medicationRef, String reference, int requested, int deducted, int missing, String reason, Status status,
                     String resolution, String resolvedBy, Instant resolvedAt, Instant createdAt) {
        this(id, facilityId, lotId, medicationRef, reference, requested, deducted, missing, reason, status, resolution, resolvedBy, resolvedAt, createdAt, null, null, null, null);
    }

    public enum Status { OPEN, RESOLVED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }
}
