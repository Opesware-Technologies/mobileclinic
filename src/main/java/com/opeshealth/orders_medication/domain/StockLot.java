package com.opeshealth.orders_medication.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/**
 * A stock lot = one medication batch at a pharmacy (TypeScript {@code InventoryItem}: name + batch, with its own quantity and expiry).
 * {@code onHand} is the projection of the movement ledger and can never be negative.
 */
public record StockLot(String id, String facilityId, String name, String genericName, Category category, Form form, String unit, Integer minThreshold, String batchNumber,
                       LocalDate expiryDate, int onHand, long version, Status status) {

    /** Typed lot status (owner answers Q-C8): only AVAILABLE lots are ever dispensed; every other status is a hard block with no override. */
    public enum Status { AVAILABLE, QUARANTINED, RECALLED, EXPIRED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }

        /** Transitions a pharmacist may make. RECALLED and EXPIRED are final; a quarantined lot is released to AVAILABLE only after review (it must then carry an unexpired expiry date). */
        public boolean canMoveTo(Status to) {
            return switch (this) {
                case AVAILABLE -> to == QUARANTINED || to == RECALLED || to == EXPIRED;
                case QUARANTINED -> to == AVAILABLE || to == RECALLED || to == EXPIRED;
                case RECALLED, EXPIRED -> false;
            };
        }
    }

    public enum Category { ANTIBIOTIC, ANALGESIC, ANTIMALARIAL, ANTIDIABETIC, ANTIHYPERTENSIVE, RESPIRATORY, SUPPLIES;
        public String db() { return name().toLowerCase(); }
        public static Category fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Form { TABLET, SYRUP, INJECTION, CREAM, SOLUTION, KIT;
        public String db() { return name().toLowerCase(); }
        public static Form fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public StockLot {
        if (name == null || name.isBlank()) throw new StockValidationException("name is required");
        if (batchNumber == null || batchNumber.isBlank()) throw new StockValidationException("batchNumber is required");
        if (status == null) status = Status.AVAILABLE;
        if (expiryDate == null && status == Status.AVAILABLE) throw new StockValidationException("a lot with no expiry date cannot be available; it is quarantined for review");
        if (category == null || form == null) throw new StockValidationException("category and form are required");
        if ((minThreshold != null && minThreshold < 0) || onHand < 0) throw new StockValidationException("quantities must be >= 0");
        if (genericName == null) genericName = "";
        if (unit == null) unit = "";
    }

    /** Lot as it was before the typed status existed: AVAILABLE. */
    public StockLot(String id, String facilityId, String name, String genericName, Category category, Form form, String unit, Integer minThreshold, String batchNumber,
                    LocalDate expiryDate, int onHand, long version) {
        this(id, facilityId, name, genericName, category, form, unit, minThreshold, batchNumber, expiryDate, onHand, version, Status.AVAILABLE);
    }

    /** The status that applies on {@code day}: an AVAILABLE lot past its expiry date is EXPIRED whatever the stored status says. */
    public Status effectiveStatus(LocalDate day) {
        return status == Status.AVAILABLE && isExpiredOn(day) ? Status.EXPIRED : status;
    }

    /** True when this lot may be dispensed on {@code day}: available, unexpired, with an expiry date. */
    public boolean isUsableOn(LocalDate day) { return effectiveStatus(day) == Status.AVAILABLE; }

    /** The reason this lot cannot be dispensed on {@code day}, or null when it can. */
    public String blockReason(LocalDate day) {
        Status e = effectiveStatus(day);
        return e == Status.AVAILABLE ? null : "lot " + batchNumber + " is " + e.db() + " and cannot be dispensed";
    }

    /** Low stock = at or below the reorder threshold (PharmacyInventory.tsx:78, {@code stockQuantity <= minThreshold}). */
    public boolean isLow() { return minThreshold != null && onHand <= minThreshold; }

    /** False = the threshold is UNSET for this item and site (never defaulted); such a lot is never reported low. */
    public boolean thresholdSet() { return minThreshold != null; }

    public boolean isExpiredOn(LocalDate day) { return expiryDate != null && expiryDate.isBefore(day); }

    /** First-expired-first-out ordering used by the pharmacy list (TypeScript sorted by expiry date ascending); stable for equal dates. */
    public static List<StockLot> fefo(List<StockLot> lots) { return lots.stream().sorted(Comparator.comparing(StockLot::expiryDate, Comparator.nullsLast(Comparator.naturalOrder()))).toList(); }

    public static class StockValidationException extends RuntimeException {
        public StockValidationException(String m) { super(m); }
    }
}
