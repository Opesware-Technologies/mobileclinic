package com.opeshealth.orders_medication.domain;

import java.time.Instant;

/** A prescribed quantity the system could not deduct (insufficient stock, unknown lot, other facility's lot): kept for the pharmacist instead of being silently clamped. */
public record Shortfall(String id, String facilityId, String lotId, String medicationRef, String reference, int requested, int deducted, int missing, String reason, Status status,
                        String resolution, String resolvedBy, Instant resolvedAt, Instant createdAt) {
    public enum Status { OPEN, RESOLVED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }
}
