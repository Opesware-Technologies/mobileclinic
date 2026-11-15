package com.opeshealth.orders_medication.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * A signed, lot-level opening count (owner answers Q-C10). Lines carry item, lot, expiry, unit, shelf, counted quantity and variance against the system balance; two different
 * authenticated people sign (a pharmacist and the clinic lead) before any opening stock can be taken from it.
 */
public record StockCount(String id, String facilityId, LocalDate countedOn, Status status, String createdBy, Instant createdAt, Instant appliedAt, List<Line> lines, List<Signature> signatures) {
    public enum Status { DRAFT, SIGNED, APPLIED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum SignerRole { PHARMACIST, CLINIC_LEAD;
        public String db() { return name().toLowerCase(); }
        public static SignerRole fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Line(int lineNo, String itemName, String genericName, StockLot.Category category, StockLot.Form form, String unit, String batchNumber, LocalDate expiryDate, String shelf,
                       int countedQuantity, int expectedQuantity, int variance) {}

    public record Signature(SignerRole role, String signer, Instant signedAt) {}

    /** A count is approved only when both roles have signed and the two signers are different people. */
    public boolean approved() {
        return signatures.stream().map(Signature::role).distinct().count() == 2 && signatures.stream().map(Signature::signer).distinct().count() == 2;
    }
}
