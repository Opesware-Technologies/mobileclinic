package com.opeshealth.budgeting_treasury_assets.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Module 56 Budgeting, treasury and fixed assets (Blueprint 2.33). Pure domain: a recorded assessment is the output of a PUBLISHED standard applied to typed inputs ({@link BudgetingTreasuryAssetsInstruments}); no value is invented here.
 * Every rule carries its standard, edition and citation, and is listed in docs/CERTIFICATION_REGISTER.md with status 'pending' until a named clinical authority verifies it.
 */
public final class BudgetingTreasuryAssets {
    private BudgetingTreasuryAssets() {}

    /** Shown with every rule: the rules were written from the published standard without access to the licensed text. */
    public static final String VERIFICATION_BANNER = "verification required: written from the published standard, pending sign-off in docs/CERTIFICATION_REGISTER.md";

    public record Rule(String code, String title, String standard, String edition, String citation, List<String> inputs) {}

    public record Evaluation(BigDecimal score, String band, List<String> flags, Map<String, Object> details) {}

    public enum Status { RECORDED, REVIEWED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    public record Assessment(String id, String facilityId, String patientId, String instrument, Map<String, Object> inputs, BigDecimal score, String band, List<String> flags, Map<String, Object> details,
                             String ruleEdition, Status status, String recordedBy, Instant recordedAt, String reviewedBy, Instant reviewedAt, String reviewNote, Instant updatedAt, long version) {
        public Assessment reviewed(String by, Instant at, String note) {
            return new Assessment(id, facilityId, patientId, instrument, inputs, score, band, flags, details, ruleEdition, Status.REVIEWED, recordedBy, recordedAt, by, at, note, at, version + 1);
        }
    }
}
