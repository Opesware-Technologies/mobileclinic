package com.opeshealth.specialty_pack.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Standards-based typed depth for the specialty modules 13, 15, 25, 26, 27, 30 and 31 (existing register keys and flags, no new module). A recorded assessment is the output of a published
 * rule ({@link SpecialtyRules}) applied to typed inputs and to the clinic-configured parameters of that rule. Nothing clinical or operational is invented: every limit that a standard leaves to
 * the facility (hold temperatures, culture thresholds, escort counts, container colours) is a clinic parameter, refused as "not configured" until the clinic sets it.
 * Every rule is listed in docs/CERTIFICATION_REGISTER.md as 'pending' until a named authority verifies it against the licensed text.
 */
public final class SpecialtyPack {
    private SpecialtyPack() {}

    /** Shown with every rule: the rules were written from memory of the published standard, without the licensed text. */
    public static final String VERIFICATION_BANNER = "verification required: written from memory of the published standard, pending sign-off in docs/CERTIFICATION_REGISTER.md";

    /** A rule: its module key (the existing flag api.&lt;module&gt;), standard, edition, citation, typed inputs and the clinic-configured parameter names. */
    public record Rule(String module, String code, String title, String standard, String edition, String citation, List<String> inputs, List<String> params) {}

    /** The outcome of a rule. {@code edition} is null unless the edition is only known at run time (a CAP checklist version), in which case it replaces the rule's own edition on the stored assessment. */
    public record Evaluation(BigDecimal score, String band, List<String> flags, Map<String, Object> details, String edition) {
        public Evaluation(BigDecimal score, String band, List<String> flags, Map<String, Object> details) { this(score, band, flags, details, null); }
    }

    /** A clinic-imported checklist definition (a CAP cancer protocol / electronic Cancer Checklist converted to the documented JSON shape; see {@link CapChecklist}). Versioned, never deleted. */
    public record Checklist(String code, String protocol, String protocolVersion, Map<String, Object> definition, String importedBy, Instant importedAt, long version) {}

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
