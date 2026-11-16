package com.opeshealth.orders_medication.domain;

import java.time.Instant;

/** One immutable entry of the stock ledger. Receipts and returns are positive, dispenses negative. A return is the only way dispensed stock is reversed (W1, D1022). */
public record StockMovement(long id, String lotId, Kind kind, int quantity, int balanceAfter, String reference, String reason, boolean expiredLot, String actor, Instant occurredAt,
                            String fefoRecommendedLot, String fefoOverrideReason, String fefoAuthorisedBy) {
    public enum Kind { RECEIPT, DISPENSE, RETURN;
        public String db() { return name().toLowerCase(); }
        public static Kind fromDb(String s) { return valueOf(s.toUpperCase()); }
    }
}
