package com.opeshealth.operations_pack.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Standards-based typed depth for the operations modules 60-69, 72, 73 and 75 (existing register keys and flags, no new module). A recorded assessment is the output of a published
 * rule ({@link OperationsRules}) applied to typed inputs and to the clinic-configured parameters of that rule. Nothing clinical or operational is invented: every limit that a standard leaves to
 * the facility (hold temperatures, culture thresholds, escort counts, container colours) is a clinic parameter, refused as "not configured" until the clinic sets it.
 * Every rule is listed in docs/CERTIFICATION_REGISTER.md as 'pending' until a named authority verifies it against the licensed text.
 */
public final class OperationsPack {
    private OperationsPack() {}

    /** Shown with every rule: the rules were written from memory of the published standard, without the licensed text. */
    public static final String VERIFICATION_BANNER = "verification required: written from memory of the published standard, pending sign-off in docs/CERTIFICATION_REGISTER.md";

    /** A rule: its module key (the existing flag api.&lt;module&gt;), standard, edition, citation, typed inputs and the clinic-configured parameter names. */
    public record Rule(String module, String code, String title, String standard, String edition, String citation, List<String> inputs, List<String> params) {}

    public record Evaluation(BigDecimal score, String band, List<String> flags, Map<String, Object> details) {}

    /** A rule's clinic-configured parameters (versioned, tenant-wide). */
    public record RuleConfig(String module, String ruleCode, Map<String, String> params, String updatedBy, Instant updatedAt, long version) {}

    /** A required clinic parameter is absent: the assessment is refused (409), never guessed. */
    public static final class NotConfigured extends RuntimeException {
        public NotConfigured(String param) { super("rule parameter not configured by the clinic: " + param); }
    }

    public enum Status { RECORDED, REVIEWED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    public record Assessment(String id, String facilityId, String module, String ruleCode, String subjectRef, Map<String, Object> inputs, Map<String, String> paramsUsed, BigDecimal score, String band,
                             List<String> flags, Map<String, Object> details, String ruleEdition, Status status, String recordedBy, Instant recordedAt, String reviewedBy, Instant reviewedAt,
                             String reviewNote, Instant updatedAt, long version) {
        public Assessment reviewed(String by, Instant at, String note) {
            return new Assessment(id, facilityId, module, ruleCode, subjectRef, inputs, paramsUsed, score, band, flags, details, ruleEdition, Status.REVIEWED, recordedBy, recordedAt, by, at, note, at, version + 1);
        }
    }
}
