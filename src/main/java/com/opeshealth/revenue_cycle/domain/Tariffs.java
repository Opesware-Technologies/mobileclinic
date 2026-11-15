package com.opeshealth.revenue_cycle.domain;

import java.time.Instant;

/**
 * Tariff price list and accounting journal. Ports TariffPriceItem / updateTariffPrice / recordJournalEntry (offlineSqlEngine.ts:3974-4036). Differences are listed in D105:
 * voucher numbers are per tenant and month (TypeScript: list length, month hard-coded to 2026-11), the recorder is the authenticated actor (TypeScript fell back to the invented
 * name 'Financial Administrator'), prices and percentages are validated, and the journal is append-only.
 */
public final class Tariffs {
    private Tariffs() {}

    public static class TariffValidationException extends RuntimeException {
        public TariffValidationException(String m) { super(m); }
    }

    private static void req(String v, String what) { if (v == null || v.isBlank()) throw new TariffValidationException(what + " is required"); }

    public enum Category { CONSULTATION, LABORATORY, PHARMACY, INPATIENT_BED, PROCEDURE, IMAGING, PACKAGE;
        public String db() { return name().toLowerCase(); }
        public static Category fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum TransactionType { PATIENT_BILLING, MOMO_COLLECTION, TARIFF_ADJUSTMENT, CNPS_SUBSIDY;
        public String db() { return name().toLowerCase(); }
        public static TransactionType fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    /** Offsetting account the TypeScript hard-coded for every price change. */
    public static final String VARIANCE_ACCOUNT_CODE = "311000";
    public static final String VARIANCE_ACCOUNT_NAME = "Operating Tariff Variance";

    public record TariffPrice(String id, Category category, String tariffCode, String name, long standardPriceXaf, int cnpsCoPayPct, long subsidizedPriceXaf, String ledgerAccountCode,
                              String ledgerAccountName, boolean taxExempt, Instant lastModifiedAt, String lastModifiedByActor, long version, String approvalId, Instant retiredAt) {
        /** A tariff as proposed or entered directly: no approval reference, not retired. */
        public TariffPrice(String id, Category category, String tariffCode, String name, long standardPriceXaf, int cnpsCoPayPct, long subsidizedPriceXaf, String ledgerAccountCode,
                           String ledgerAccountName, boolean taxExempt, Instant lastModifiedAt, String lastModifiedByActor, long version) {
            this(id, category, tariffCode, name, standardPriceXaf, cnpsCoPayPct, subsidizedPriceXaf, ledgerAccountCode, ledgerAccountName, taxExempt, lastModifiedAt, lastModifiedByActor, version, null, null);
        }

        public TariffPrice {
            if (category == null) throw new TariffValidationException("category is required");
            req(tariffCode, "tariff code"); req(name, "name"); req(ledgerAccountCode, "ledger account code"); req(ledgerAccountName, "ledger account name");
            if (standardPriceXaf < 0 || subsidizedPriceXaf < 0) throw new TariffValidationException("prices cannot be negative");
            if (cnpsCoPayPct < 0 || cnpsCoPayPct > 100) throw new TariffValidationException("CNPS co-pay must be between 0 and 100");
            tariffCode = tariffCode.trim();
            name = name.trim();
        }

        /** Applies the supplied fields (null = unchanged), as TypeScript's Partial update; bumps the version. */
        public TariffPrice with(Long standard, Integer coPay, Long subsidized, String ledgerCode, String ledgerName, Boolean exempt, String newName, Instant at, String actor) {
            return new TariffPrice(id, category, tariffCode, newName == null ? name : newName, standard == null ? standardPriceXaf : standard, coPay == null ? cnpsCoPayPct : coPay,
                    subsidized == null ? subsidizedPriceXaf : subsidized, ledgerCode == null ? ledgerAccountCode : ledgerCode, ledgerName == null ? ledgerAccountName : ledgerName,
                    exempt == null ? taxExempt : exempt, at, actor, version + 1, approvalId, retiredAt);
        }
    }

    /** A proposed tariff change (maker-checker, D1080). {@code proposed} holds the field values; only an approved change is ever applied to the price list. */
    public record TariffChange(String id, String op, String tariffId, String tariffCode, Long baseVersion, java.util.Map<String, Object> proposed, String status, String maker, Instant madeAt,
                               String checker, Instant decidedAt, String decisionNote, String appliedRef) {}

    /** The draft that creates {@code t} once approved. */
    public static TariffChange createChange(String id, TariffPrice t, String maker, Instant at) {
        java.util.Map<String, Object> p = new java.util.LinkedHashMap<>();
        p.put("category", t.category().db()); p.put("tariffCode", t.tariffCode()); p.put("name", t.name()); p.put("standardPriceXaf", t.standardPriceXaf()); p.put("cnpsCoPayPct", t.cnpsCoPayPct());
        p.put("subsidizedPriceXaf", t.subsidizedPriceXaf()); p.put("ledgerAccountCode", t.ledgerAccountCode()); p.put("ledgerAccountName", t.ledgerAccountName()); p.put("taxExempt", t.taxExempt());
        return new TariffChange(id, "create", null, t.tariffCode(), null, p, "draft", maker, at, null, null, null, null);
    }

    /** The draft that turns {@code before} into {@code after} once approved (only the fields that differ). */
    public static TariffChange updateChange(String id, TariffPrice before, TariffPrice after, String maker, Instant at) {
        java.util.Map<String, Object> p = new java.util.LinkedHashMap<>();
        if (!after.name().equals(before.name())) p.put("name", after.name());
        if (after.standardPriceXaf() != before.standardPriceXaf()) p.put("standardPriceXaf", after.standardPriceXaf());
        if (after.cnpsCoPayPct() != before.cnpsCoPayPct()) p.put("cnpsCoPayPct", after.cnpsCoPayPct());
        if (after.subsidizedPriceXaf() != before.subsidizedPriceXaf()) p.put("subsidizedPriceXaf", after.subsidizedPriceXaf());
        if (!after.ledgerAccountCode().equals(before.ledgerAccountCode())) p.put("ledgerAccountCode", after.ledgerAccountCode());
        if (!after.ledgerAccountName().equals(before.ledgerAccountName())) p.put("ledgerAccountName", after.ledgerAccountName());
        if (after.taxExempt() != before.taxExempt()) p.put("taxExempt", after.taxExempt());
        return new TariffChange(id, "update", before.id(), before.tariffCode(), before.version(), p, "draft", maker, at, null, null, null, null);
    }

    public record JournalEntry(String id, Instant entryDate, String voucherNumber, TransactionType type, String debitCode, String debitName, String creditCode, String creditName,
                               long amountXaf, String referenceId, String description, String recordedByActor) {
        public JournalEntry {
            if (type == null) throw new TariffValidationException("transaction type is required");
            req(debitCode, "debit account code"); req(debitName, "debit account name"); req(creditCode, "credit account code"); req(creditName, "credit account name");
            req(referenceId, "reference id"); req(description, "description");
            if (debitCode.trim().equals(creditCode.trim())) throw new TariffValidationException("debit and credit accounts must differ");
            if (amountXaf <= 0) throw new TariffValidationException("amount must be positive");
        }
    }

    /** The journal entry TypeScript auto-recorded when a standard price changed. Direction is not encoded (TypeScript used |new - old|); both prices are in the description. */
    public static JournalEntry priceChange(String entryId, Instant at, String voucher, TariffPrice before, TariffPrice after, String actor) {
        return new JournalEntry(entryId, at, voucher, TransactionType.TARIFF_ADJUSTMENT, after.ledgerAccountCode(), after.ledgerAccountName(), VARIANCE_ACCOUNT_CODE, VARIANCE_ACCOUNT_NAME,
                Math.abs(after.standardPriceXaf() - before.standardPriceXaf()), after.tariffCode(),
                "Tariff update for " + after.name() + " (" + before.standardPriceXaf() + " -> " + after.standardPriceXaf() + " XAF)", actor);
    }
}
