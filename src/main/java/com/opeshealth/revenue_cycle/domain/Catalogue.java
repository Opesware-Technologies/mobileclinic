package com.opeshealth.revenue_cycle.domain;

import java.time.Instant;

/**
 * The clinic's own catalogue of medications, lab tests, imaging studies, services/procedures and bed types (D372). Nothing is seeded: every item is created by the clinic
 * (API or import). An item names the clinic tariff (by tariff code) that prices it; no item, tariff or price is invented here.
 */
public final class Catalogue {
    private Catalogue() {}

    public static class CatalogueValidationException extends RuntimeException {
        public CatalogueValidationException(String m) { super(m); }
    }

    public enum Kind { MEDICATION, LAB_TEST, IMAGING, SERVICE, BED, PACKAGE;
        public String db() { return name().toLowerCase(); }
        public static Kind fromDb(String s) { return valueOf(s.toUpperCase()); }

        /** The invoice-line category a charge of this kind lands in (imaging is a procedure: the TypeScript invoice categories have no imaging value). */
        public Billing.Category lineCategory() {
            return switch (this) {
                case MEDICATION -> Billing.Category.PHARMACY;
                case LAB_TEST -> Billing.Category.LAB;
                case IMAGING, SERVICE, PACKAGE -> Billing.Category.PROCEDURE;   // a package (forfait) is priced as one flat line; the invoice categories have no package value
                case BED -> Billing.Category.BED;
            };
        }
    }

    public record Item(String id, Kind kind, String code, String name, String tariffCode, boolean active, String createdByActor, Instant createdAt, Instant updatedAt, long version) {
        public Item {
            if (kind == null) throw new CatalogueValidationException("kind is required");
            if (code == null || code.isBlank()) throw new CatalogueValidationException("code is required");
            if (name == null || name.isBlank()) throw new CatalogueValidationException("name is required");
            code = code.trim();
            name = name.trim();
            tariffCode = tariffCode == null || tariffCode.isBlank() ? null : tariffCode.trim();
        }

        public Item with(String newName, String newTariffCode, Boolean isActive, Instant at) {
            return new Item(id, kind, code, newName == null ? name : newName, newTariffCode == null ? tariffCode : newTariffCode, isActive == null ? active : isActive, createdByActor, createdAt, at, version + 1);
        }
    }
}
