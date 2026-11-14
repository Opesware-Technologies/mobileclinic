package com.opeshealth.research_ctms.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Facility data-licensing agreements and their compensation balance. Ports FacilityDataLicensingAgreement and the licensing methods of the offline engine (types/index.ts:987, offlineSqlEngine.ts:4791-5050).
 * Differences from the TypeScript are listed in D46: no fabricated defaults (4,200 records, 21,000 XAF, a signed date and a placeholder hash were invented on creation), a real SHA-256 seal at signing,
 * no payout or in-kind claim before the agreement is active, positive whole quantities only, stock respected, whole-XAF accrual with an exact carried remainder.
 */
public final class Licensing {
    private Licensing() {}

    public static class LicensingValidationException extends RuntimeException {
        public LicensingValidationException(String m) { super(m); }
    }

    private static String req(String v, String what) {
        if (v == null || v.isBlank()) throw new LicensingValidationException(what + " is required");
        return v.trim();
    }

    /** Vocabulary strings are exactly those of the TypeScript unions. */
    public enum Status {
        ACTIVE("active"), PENDING_SIGNATURE("pending_signature"), SUSPENDED("suspended");
        private final String db;
        Status(String d) { db = d; }
        public String db() { return db; }
        public static Status fromDb(String s) { for (Status x : values()) if (x.db.equals(s)) return x; throw new IllegalArgumentException("unknown status"); }
    }

    public enum LicenseType {
        ACADEMIC_CLINICAL("Academic & Clinical Research License"), PUBLIC_HEALTH("Public Health & Epidemiological Surveillance License"), COMMERCIAL_AI("Commercial Life Sciences & AI Training License"),
        ENTERPRISE("Enterprise Research & Public Health License"), ACADEMIC_NON_PROFIT("Academic Non-Profit Grant"), RESTRICTED_SURVEILLANCE("Restricted Surveillance Only");
        private final String db;
        LicenseType(String d) { db = d; }
        public String db() { return db; }
        public static LicenseType fromDb(String s) { for (LicenseType x : values()) if (x.db.equals(s)) return x; throw new IllegalArgumentException("unknown licenseType"); }
    }

    public enum Purpose {
        EPIDEMIOLOGICAL_SURVEILLANCE, PHARMACOVIGILANCE_AMR, ACADEMIC_CLINICAL_RESEARCH, SUPPLY_CHAIN_LOGISTICS, COMMERCIAL_AI_TRAINING;
        public String db() { return name().toLowerCase(); }
        public static Purpose fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Standard {
        HIPAA_SAFE_HARBOR, AU_DATA_CONVENTION_MINSANTE, GDPR_HEALTH_COMPLIANT;
        public String db() { return name(); }
        public static Standard fromDb(String s) { return valueOf(s); }
    }

    public enum Compensation {
        CASH_XAF, MEDICATION_SHIPMENT, HOSPITAL_BEDS, DIAGNOSTIC_EQUIPMENT, HYBRID_SPLIT;
        public String db() { return name().toLowerCase(); }
        public static Compensation fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum InKindCategory {
        MEDICATIONS("Medications"), BEDS("Beds & Furniture"), DIAGNOSTIC("Diagnostic Equipment");
        private final String db;
        InKindCategory(String d) { db = d; }
        public String db() { return db; }
        public static InKindCategory fromDb(String s) { for (InKindCategory x : values()) if (x.db.equals(s)) return x; throw new IllegalArgumentException("unknown preferredInKindCategory"); }
    }

    /** Reference data ported from DISTRIBUTION_PARTNERS / IN_KIND_CATALOG (pharmacyDataEngine.ts), loaded from a golden file. */
    public record Partner(String id, String name, int deliveryLeadDays) {}
    public record Product(String id, String partnerId, String partnerName, String name, InKindCategory category, String sku, long unitValueXaf, long equivalentRecordVolume, boolean inStock) {}

    /** Terms sealed by the signature. Changing any of them on an active agreement would silently invalidate the contract seal, so it is refused. */
    public record Terms(LicenseType licenseType, Set<Purpose> purposesAllowed, Standard complianceStandard, boolean enforceSafeHarbor, boolean prohibitReidentification) {
        public Terms {
            if (licenseType == null || complianceStandard == null) throw new LicensingValidationException("licenseType and complianceStandard are required");
            if (purposesAllowed == null || purposesAllowed.isEmpty()) throw new LicensingValidationException("at least one allowed purpose is required");
            purposesAllowed = Set.copyOf(purposesAllowed);
        }
    }

    public record Compensating(Compensation model, long cashPerHundredRecordsXaf, Integer hybridCashPercentage, Integer hybridInKindPercentage, String preferredPartnerId, InKindCategory preferredCategory) {
        public Compensating {
            if (model == null) throw new LicensingValidationException("compensationModel is required");
            if (cashPerHundredRecordsXaf <= 0) throw new LicensingValidationException("cashPerHundredRecordsXaf must be positive");
            if (model == Compensation.HYBRID_SPLIT) {
                if (hybridCashPercentage == null || hybridInKindPercentage == null) throw new LicensingValidationException("a hybrid split needs both percentages");
                if (hybridCashPercentage < 0 || hybridInKindPercentage < 0 || hybridCashPercentage + hybridInKindPercentage != 100) throw new LicensingValidationException("hybrid percentages must be between 0 and 100 and add up to 100");
            } else if ((hybridCashPercentage != null && (hybridCashPercentage < 0 || hybridCashPercentage > 100)) || (hybridInKindPercentage != null && (hybridInKindPercentage < 0 || hybridInKindPercentage > 100))) {
                throw new LicensingValidationException("percentages must be between 0 and 100");
            }
        }
    }

    public record Agreement(String id, String facilityId, String facilityName, String facilityCode, Status status, Terms terms, Compensating compensation, long totalRecordsContributed, int accrualRemainder, long accruedBalanceXaf,
                            long totalCashDisbursedXaf, long totalInKindClaimedXaf, String signatoryName, String signatoryTitle, Instant signedAt, String contractHash, String createdByActor, Instant createdAt, long version) {
        public Agreement {
            req(facilityId, "facilityId"); req(facilityName, "facilityName"); req(facilityCode, "facilityCode");
            if (terms == null || compensation == null) throw new LicensingValidationException("terms and compensation are required");
            if (accruedBalanceXaf < 0) throw new LicensingValidationException("balance cannot be negative");
        }

        public static Agreement draft(String id, String facilityId, String facilityName, String facilityCode, Terms terms, Compensating comp, String actor, Instant now) {
            return new Agreement(id, facilityId, facilityName, facilityCode, Status.PENDING_SIGNATURE, terms, comp, 0, 0, 0, 0, 0, null, null, null, null, actor, now, 1);
        }

        /** Signing seals the exact terms with a SHA-256 hash (TypeScript wrote a fixed placeholder string). */
        public Agreement signed(String name, String title, Instant at) {
            if (status == Status.ACTIVE) throw new LicensingValidationException("the agreement is already signed");
            String n = req(name, "signatory name"), t = req(title, "signatory title");
            return new Agreement(id, facilityId, facilityName, facilityCode, Status.ACTIVE, terms, compensation, totalRecordsContributed, accrualRemainder, accruedBalanceXaf, totalCashDisbursedXaf, totalInKindClaimedXaf, n, t, at,
                    seal(this, n, t, at), createdByActor, createdAt, version);
        }

        public Agreement withTermsAndCompensation(Terms newTerms, Compensating newComp) {
            if (newTerms != null && !newTerms.equals(terms) && status == Status.ACTIVE) throw new LicensingValidationException("the sealed terms of an active agreement cannot be changed");
            return new Agreement(id, facilityId, facilityName, facilityCode, status, newTerms == null ? terms : newTerms, newComp == null ? compensation : newComp, totalRecordsContributed, accrualRemainder, accruedBalanceXaf,
                    totalCashDisbursedXaf, totalInKindClaimedXaf, signatoryName, signatoryTitle, signedAt, contractHash, createdByActor, createdAt, version);
        }

        private void requireActive() {
            if (status != Status.ACTIVE) throw new LicensingValidationException("the agreement must be active (signed) before compensation can be paid out or claimed");
        }

        /** Accrual of de-identified records contributed: count x rate / 100, whole XAF; the sub-XAF remainder is carried exactly (TypeScript accrued fractions of a franc). */
        public Agreement accrued(long count) {
            if (count <= 0) throw new LicensingValidationException("count must be positive");
            long units = Math.addExact(accrualRemainder, Math.multiplyExact(count, compensation.cashPerHundredRecordsXaf()));
            return new Agreement(id, facilityId, facilityName, facilityCode, status, terms, compensation, Math.addExact(totalRecordsContributed, count), (int) (units % 100), Math.addExact(accruedBalanceXaf, units / 100), totalCashDisbursedXaf,
                    totalInKindClaimedXaf, signatoryName, signatoryTitle, signedAt, contractHash, createdByActor, createdAt, version);
        }

        public Agreement cashPaid(long amountXaf) {
            requireActive();
            if (amountXaf <= 0) throw new LicensingValidationException("amount must be positive");
            if (amountXaf > accruedBalanceXaf) throw new LicensingValidationException("insufficient accrued balance");
            return new Agreement(id, facilityId, facilityName, facilityCode, status, terms, compensation, totalRecordsContributed, accrualRemainder, accruedBalanceXaf - amountXaf, Math.addExact(totalCashDisbursedXaf, amountXaf),
                    totalInKindClaimedXaf, signatoryName, signatoryTitle, signedAt, contractHash, createdByActor, createdAt, version);
        }

        public Agreement inKindClaimed(long valueXaf) {
            requireActive();
            if (valueXaf <= 0) throw new LicensingValidationException("value must be positive");
            if (valueXaf > accruedBalanceXaf) throw new LicensingValidationException("insufficient accrued balance");
            return new Agreement(id, facilityId, facilityName, facilityCode, status, terms, compensation, totalRecordsContributed, accrualRemainder, accruedBalanceXaf - valueXaf, totalCashDisbursedXaf,
                    Math.addExact(totalInKindClaimedXaf, valueXaf), signatoryName, signatoryTitle, signedAt, contractHash, createdByActor, createdAt, version);
        }
    }

    /** Value and records for an in-kind claim. TypeScript did not check stock, and accepted zero or negative quantities (a negative quantity would have credited the balance). */
    public record Claim(long totalValueXaf, long recordsDeducted) {}

    public static Claim claim(Product p, int quantity) {
        if (p == null) throw new LicensingValidationException("product not found in the in-kind catalogue");
        if (quantity <= 0) throw new LicensingValidationException("quantity must be a positive whole number");
        if (!p.inStock()) throw new LicensingValidationException("product is out of stock");
        return new Claim(Math.multiplyExact(p.unitValueXaf(), (long) quantity), Math.multiplyExact(p.equivalentRecordVolume(), (long) quantity));
    }

    /** Tracking prefix exactly as TypeScript chooses it from the partner id. */
    public static String trackingPrefix(String partnerId) {
        return partnerId.contains("laborex") ? "LBX" : partnerId.contains("cename") ? "CNM" : "BMD";
    }

    /** Canonical, order-independent seal over the sealed terms, the facility and the signature; real SHA-256 (TypeScript: "SHA256:SIGNED-<facility>-<hex time>-VALIDATED"). */
    public static String seal(Agreement a, String signatoryName, String signatoryTitle, Instant at) {
        List<String> purposes = a.terms().purposesAllowed().stream().map(Purpose::db).sorted().toList();
        String canonical = String.join("|", a.facilityId(), a.facilityCode(), a.terms().licenseType().db(), String.join(",", purposes), a.terms().complianceStandard().db(),
                String.valueOf(a.terms().enforceSafeHarbor()), String.valueOf(a.terms().prohibitReidentification()), signatoryName, signatoryTitle, at.toString());
        try {
            return "SHA256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Set<Purpose> purposes(Iterable<Purpose> in) {
        Set<Purpose> out = new LinkedHashSet<>();
        in.forEach(out::add);
        return out;
    }
}
