package com.opeshealth.workforce.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.regex.Pattern;

/**
 * Clinic salary configuration (D830): pure data types and validation, no I/O. The clinic enters every figure; nothing here is a default, a rate or a scale.
 * All money is whole XAF (long). History is insert-only: a correction is a new version; the one in force on a date is the latest effective on or before it.
 */
public final class PayConfig {
    private PayConfig() {}

    public static final long MAX_XAF = 9_999_999_999L;
    private static final Pattern GRADE = Pattern.compile("^[A-Z0-9][A-Z0-9_.-]{0,39}$");

    public static class PayValidationException extends RuntimeException {
        public PayValidationException(String m) { super(m); }
    }

    /** The pay components of an employee. {@code baseSalaryXaf} may be null when the grade supplies it (resolved from the scale in force on the pay period). */
    public record Components(String gradeCode, Long baseSalaryXaf, long onCallAllowanceXaf, long clinicalRiskAllowanceXaf, long transportHousingAllowanceXaf, long otherAllowancesXaf, long bonusXaf,
                             long fixedDeductionsXaf, long overtimeRatePerHourXaf) {
        public Components {
            gradeCode = grade(gradeCode);
            if (gradeCode == null && baseSalaryXaf == null) throw new PayValidationException("give a grade or a base salary");
            if (baseSalaryXaf != null) money(baseSalaryXaf, "baseSalaryXaf");
            money(onCallAllowanceXaf, "onCallAllowanceXaf");
            money(clinicalRiskAllowanceXaf, "clinicalRiskAllowanceXaf");
            money(transportHousingAllowanceXaf, "transportHousingAllowanceXaf");
            money(otherAllowancesXaf, "otherAllowancesXaf");
            money(bonusXaf, "bonusXaf");
            money(fixedDeductionsXaf, "fixedDeductionsXaf");
            money(overtimeRatePerHourXaf, "overtimeRatePerHourXaf");
        }
    }

    /** A proposed pay change (maker-checker, D1090). {@code payload} holds the proposed values; only an approved change is applied as a new version. */
    public record PayChange(String id, String kind, String subjectKey, java.util.Map<String, Object> payload, String status, String maker, Instant madeAt, String checker, Instant decidedAt, String decisionNote, String appliedRef) {}

    public record Config(String id, String employeeId, int versionNo, LocalDate effectiveFrom, Components c, String note, Instant createdAt, String createdBy) {}

    public record Scale(String id, String gradeCode, String label, LocalDate effectiveFrom, long baseSalaryXaf, int versionNo, Instant createdAt, String createdBy) {
        public Scale {
            gradeCode = grade(gradeCode);
            if (gradeCode == null) throw new PayValidationException("gradeCode is required");
            money(baseSalaryXaf, "baseSalaryXaf");
        }
    }

    public record Settings(String periodType, Integer payDayOfMonth, String defaultPaymentMethod, Instant updatedAt, String updatedBy, long version) {}

    /** The configuration in force with its base salary worked out: the explicit base, else the grade's scale amount on the period's first day (null when neither exists). */
    public record Resolved(Config config, Long baseSalaryXaf, boolean baseFromScale) {}

    /** What a generated payslip used (the amounts are on the payslip itself). */
    public record PaySource(String payslipId, String payConfigId, int payConfigVersion, LocalDate payConfigEffectiveFrom, String gradeCode, boolean baseFromScale, long statutorySetId, long otherAllowancesXaf,
                            long bonusXaf, long fixedDeductionsXaf, long overtimeRatePerHourXaf, Instant createdAt, String approvalId) {
        /** As generated (the database stamps the approval id of the configuration used). */
        public PaySource(String payslipId, String payConfigId, int payConfigVersion, LocalDate payConfigEffectiveFrom, String gradeCode, boolean baseFromScale, long statutorySetId, long otherAllowancesXaf,
                         long bonusXaf, long fixedDeductionsXaf, long overtimeRatePerHourXaf, Instant createdAt) {
            this(payslipId, payConfigId, payConfigVersion, payConfigEffectiveFrom, gradeCode, baseFromScale, statutorySetId, otherAllowancesXaf, bonusXaf, fixedDeductionsXaf, overtimeRatePerHourXaf, createdAt, null);
        }
    }

    public static String grade(String g) {
        if (g == null || g.isBlank()) return null;
        String n = g.trim().toUpperCase(java.util.Locale.ROOT);
        if (!GRADE.matcher(n).matches()) throw new PayValidationException("gradeCode must be 1-40 letters, digits, '_', '.' or '-'");
        return n;
    }

    public static long money(long v, String what) {
        if (v < 0 || v > MAX_XAF) throw new PayValidationException(what + " must be a whole number of XAF between 0 and " + MAX_XAF);
        return v;
    }
}
