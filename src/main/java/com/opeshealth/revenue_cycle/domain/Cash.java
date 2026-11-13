package com.opeshealth.revenue_cycle.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Payer conventions, letters of guarantee (prise en charge) and cashier shifts. Ports createPayerConvention / issueLetterOfGuarantee / consumePriseEnChargeAmount
 * (offlineSqlEngine.ts:5896-5965) and open/closeCashierShift (offlineSqlEngine.ts:5967-6025, wave1Engine.ts:128-180). Differences are listed in D40.
 */
public final class Cash {
    private Cash() {}

    public static class CashValidationException extends RuntimeException {
        public CashValidationException(String m) { super(m); }
    }

    private static void req(String v, String what) { if (v == null || v.isBlank()) throw new CashValidationException(what + " is required"); }

    private static void pct(int v, String what) { if (v < 0 || v > 100) throw new CashValidationException(what + " must be between 0 and 100"); }

    public enum PayerType { NATIONAL_SOCIAL_SECURITY, PRIVATE_INSURER, MUTUELLE_DE_SANTE, CSU_UHC, NGO_SPONSOR;
        public String db() { return name().toLowerCase(); }
        public static PayerType fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Channel { API_REST, EDI_837, PAPER_BORDEREAU, PORTAL;
        public String db() { return name(); }
        public static Channel fromDb(String s) { return valueOf(s); }
    }

    public enum ConventionStatus { ACTIVE, PENDING, SUSPENDED, EXPIRED;
        public String db() { return name().toLowerCase(); }
        public static ConventionStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Convention(String id, String code, String payerName, PayerType payerType, int negotiatedDiscountPct, int defaultCoPayPct, long annualCeilingPerBeneficiaryXaf, Channel channel,
                             int paymentTermsDays, LocalDate validFrom, LocalDate validUntil, ConventionStatus status, String contactPerson, String contactPhone, String createdByActor, Instant createdAt, long version) {
        public Convention {
            req(payerName, "payer name");
            if (payerType == null || channel == null) throw new CashValidationException("payer type and claim channel are required");
            pct(negotiatedDiscountPct, "negotiated discount");
            pct(defaultCoPayPct, "default co-pay");
            if (annualCeilingPerBeneficiaryXaf < 0 || paymentTermsDays < 0) throw new CashValidationException("ceiling and payment terms cannot be negative");
            if (validFrom == null || validUntil == null || validFrom.isAfter(validUntil)) throw new CashValidationException("validity dates are required and validFrom must not be after validUntil");
            if (status == null) status = ConventionStatus.ACTIVE;
        }
    }

    public enum Service { CONSULTATION, LABORATORY, PHARMACY, INPATIENT_BED, PROCEDURE, IMAGING;
        public String db() { return name().toLowerCase(); }
        public static Service fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum LetterStatus { ACTIVE, EXHAUSTED, EXPIRED, REVOKED;
        public String db() { return name().toLowerCase(); }
        public static LetterStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Letter(String id, String facilityId, String pecNumber, String patientId, String patientName, String conventionId, String payerName, int coveragePct, long ceilingAmountXaf,
                         long consumedAmountXaf, List<Service> coveredServices, LocalDate issuedAt, LocalDate expiresAt, String authorizedByActor, String diagnosisCode, LetterStatus status, String notes, long version) {
        public Letter {
            pct(coveragePct, "coverage");
            if (ceilingAmountXaf < 0) throw new CashValidationException("ceiling cannot be negative");
            if (issuedAt == null || expiresAt == null || issuedAt.isAfter(expiresAt)) throw new CashValidationException("issue/expiry dates are required and expiry must not precede issue");
            if (coveredServices == null || coveredServices.isEmpty()) throw new CashValidationException("at least one covered service is required");
            coveredServices = List.copyOf(coveredServices);
            if (status == null) status = LetterStatus.ACTIVE;
        }

        public long remainingXaf() { return ceilingAmountXaf - consumedAmountXaf; }

        /**
         * Consumes part of the ceiling. TypeScript silently clamped to the ceiling and dropped the excess and ignored status and expiry; here only an ACTIVE, unexpired
         * letter can be consumed, the amount must be positive and cannot exceed the remaining ceiling. Reaching the ceiling exhausts the letter (as TypeScript).
         */
        public Letter consume(long amountXaf, LocalDate today) {
            if (status != LetterStatus.ACTIVE) throw new CashValidationException("the letter is " + status.db() + " and cannot be consumed");
            if (today.isAfter(expiresAt)) throw new CashValidationException("the letter has expired");
            if (amountXaf <= 0) throw new CashValidationException("amount must be positive");
            if (amountXaf > remainingXaf()) throw new CashValidationException("amount exceeds the remaining ceiling");
            long used = consumedAmountXaf + amountXaf;
            return new Letter(id, facilityId, pecNumber, patientId, patientName, conventionId, payerName, coveragePct, ceilingAmountXaf, used, coveredServices, issuedAt, expiresAt, authorizedByActor,
                    diagnosisCode, used >= ceilingAmountXaf ? LetterStatus.EXHAUSTED : LetterStatus.ACTIVE, notes, version);
        }
    }

    public enum ShiftStatus { OPEN, CLOSED_BALANCED, CLOSED_VARIANCE;
        public String db() { return name().toLowerCase(); }
        public static ShiftStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Shift(String id, String facilityId, String shiftCode, String cashierActor, String cashierName, String deskName, Instant openedAt, Instant closedAt, ShiftStatus status,
                        long openingFloatXaf, long cashCollectedXaf, long mtnMomoCollectedXaf, long orangeMoneyCollectedXaf, long insurancePecVouchersXaf, long refundsDisbursedXaf,
                        Long countedPhysicalCashXaf, Long varianceXaf, String supervisorSignOff, String notes, long version) {
        public Shift {
            req(deskName, "desk name");
            if (openingFloatXaf < 0) throw new CashValidationException("opening float cannot be negative");
        }

        /** expected = opening float + cash collected - refunds (the TypeScript close formula). Mobile money and insurance vouchers are not physical cash. */
        public long expectedClosingCashXaf() { return openingFloatXaf + cashCollectedXaf - refundsDisbursedXaf; }

        public static Shift open(String id, String facilityId, String code, String actor, String cashierName, String desk, Instant now, long float0, String notes) {
            return new Shift(id, facilityId, code, actor, cashierName == null || cashierName.isBlank() ? actor : cashierName, desk, now, null, ShiftStatus.OPEN, float0, 0, 0, 0, 0, 0, null, null, null, notes, 1);
        }

        /**
         * Attributes a payment to this open shift (TypeScript never updated the shift totals, so its closing reconciliation always compared the count with the opening float).
         * Only cash changes the expected drawer; MTN/Orange Money and insurance are tallied separately; other methods are not part of a shift tally.
         */
        public Shift withPayment(Cash.TenderKind kind, long amount) {
            if (status != ShiftStatus.OPEN) throw new CashValidationException("the shift is closed");
            return new Shift(id, facilityId, shiftCode, cashierActor, cashierName, deskName, openedAt, closedAt, status, openingFloatXaf, cashCollectedXaf + (kind == TenderKind.CASH ? amount : 0),
                    mtnMomoCollectedXaf + (kind == TenderKind.MTN ? amount : 0), orangeMoneyCollectedXaf + (kind == TenderKind.ORANGE ? amount : 0),
                    insurancePecVouchersXaf + (kind == TenderKind.INSURANCE ? amount : 0), refundsDisbursedXaf, null, null, null, notes, version);
        }

        public Shift closed(long counted, String signOff, String noteText, Instant now) {
            if (status != ShiftStatus.OPEN) throw new CashValidationException("only an open shift can be closed");
            if (counted < 0) throw new CashValidationException("counted cash cannot be negative");
            req(signOff, "supervisor sign-off");
            long variance = counted - expectedClosingCashXaf();
            return new Shift(id, facilityId, shiftCode, cashierActor, cashierName, deskName, openedAt, now, variance == 0 ? ShiftStatus.CLOSED_BALANCED : ShiftStatus.CLOSED_VARIANCE, openingFloatXaf,
                    cashCollectedXaf, mtnMomoCollectedXaf, orangeMoneyCollectedXaf, insurancePecVouchersXaf, refundsDisbursedXaf, counted, variance, signOff.trim(), noteText == null || noteText.isBlank() ? notes : noteText, version);
        }
    }

    public enum TenderKind { CASH, MTN, ORANGE, INSURANCE, OTHER;
        public static TenderKind of(Billing.Method method, String provider) {
            String p = provider == null ? "" : provider.toUpperCase();
            return switch (method) {
                case CASH -> CASH;
                case INSURANCE -> INSURANCE;
                case MOBILE_MONEY -> p.contains("MTN") ? MTN : p.contains("ORANGE") ? ORANGE : OTHER;
                case BANK_TRANSFER -> OTHER;
            };
        }
    }
}
