package com.opeshealth.orders_medication.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/**
 * A stock lot = one medication batch at a pharmacy (TypeScript {@code InventoryItem}: name + batch, with its own quantity and expiry).
 * {@code onHand} is the projection of the movement ledger and can never be negative.
 */
public record StockLot(String id, String facilityId, String name, String genericName, Category category, Form form, String unit, int minThreshold, String batchNumber,
                       LocalDate expiryDate, int onHand, long version) {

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
        if (expiryDate == null) throw new StockValidationException("expiryDate is required");
        if (category == null || form == null) throw new StockValidationException("category and form are required");
        if (minThreshold < 0 || onHand < 0) throw new StockValidationException("quantities must be >= 0");
        if (genericName == null) genericName = "";
        if (unit == null) unit = "";
    }

    /** Low stock = at or below the reorder threshold (PharmacyInventory.tsx:78, {@code stockQuantity <= minThreshold}). */
    public boolean isLow() { return onHand <= minThreshold; }

    public boolean isExpiredOn(LocalDate day) { return expiryDate.isBefore(day); }

    /** First-expired-first-out ordering used by the pharmacy list (TypeScript sorted by expiry date ascending); stable for equal dates. */
    public static List<StockLot> fefo(List<StockLot> lots) { return lots.stream().sorted(Comparator.comparing(StockLot::expiryDate)).toList(); }

    public static class StockValidationException extends RuntimeException {
        public StockValidationException(String m) { super(m); }
    }
}
