package com.opeshealth.research_ctms.domain;

import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * De-identification pipeline configuration. Ports DeidentificationPipelineConfig/CustomPiiRule and save/deleteDeidentificationPipeline (types/index.ts:1235-1292, offlineSqlEngine.ts:5542-5578).
 * Only the configuration is converted (D48): executing a pipeline stays in the TypeScript clinical de-identifier. Differences: ids are server-generated, the salt is write-only, custom regex rules must compile
 * and are length-limited, built-in origins are protected from retirement exactly as the TypeScript protected them, and "delete" retires instead of removing.
 */
public final class DeidPipelines {
    private DeidPipelines() {}

    public static final int MAX_PATTERN_LENGTH = 500;

    public static class PipelineValidationException extends RuntimeException {
        public PipelineValidationException(String m) { super(m); }
    }

    private static String req(String v, String what) {
        if (v == null || v.isBlank()) throw new PipelineValidationException(what + " is required");
        return v.trim();
    }

    public enum Origin {
        HIPAA_SAFE_HARBOR, STRICT_AI_CORPUS, PHARMACOVIGILANCE_REGIONAL, CUSTOM;
        public String db() { return name().toLowerCase(); }
        public static Origin fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Age { SAFE_HARBOR_5YR_90PLUS, DECADE_10YR_90PLUS, BROAD_LIFECYCLE_STRATA, SUPPRESS_AGE;
        public String db() { return name().toLowerCase(); }
        public static Age fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Temporal { YEAR_QUARTER_OFFSET, YEAR_ONLY, EPI_WEEK, REDACT_ALL_DATES;
        public String db() { return name().toLowerCase(); }
        public static Temporal fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Geo { REGION_ONLY, COUNTRY_ONLY, REDACT_ALL_GEO;
        public String db() { return name().toLowerCase(); }
        public static Geo fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum RuleType { REGEX, KEYWORD_LIST, FIELD_SUPPRESS, HASH_PSEUDONYMIZE;
        public String db() { return name().toLowerCase(); }
        public static RuleType fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Scope { FREE_TEXT, STRUCTURED_FIELDS, ALL;
        public String db() { return name().toLowerCase(); }
        public static Scope fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record StandardRules(boolean scrubNames, boolean scrubPhones, boolean scrubEmails, boolean scrubDates, boolean scrubNationalIds, boolean scrubLocations, boolean clampOver89) {}

    public record CustomRule(String id, String name, String description, RuleType ruleType, String pattern, String replacement, Scope scope, boolean caseSensitive, boolean enabled) {
        public CustomRule {
            req(id, "rule id"); req(name, "rule name"); req(pattern, "rule pattern");
            if (replacement == null) throw new PipelineValidationException("rule replacement is required");
            if (ruleType == null || scope == null) throw new PipelineValidationException("rule type and scope are required");
            if (pattern.length() > MAX_PATTERN_LENGTH) throw new PipelineValidationException("rule pattern is limited to " + MAX_PATTERN_LENGTH + " characters");
            if (ruleType == RuleType.REGEX) {
                try { Pattern.compile(pattern); } catch (PatternSyntaxException e) { throw new PipelineValidationException("rule '" + name + "' is not a valid regular expression"); }
            }
        }
    }

    public record Pipeline(String id, String name, String description, Origin origin, String pseudonymSalt, String pseudonymPrefix, Age age, Temporal temporal, Geo geo, StandardRules standardRules, List<CustomRule> customRules,
                           String createdByActor, Instant createdAt, Instant updatedAt, Instant retiredAt, long version) {
        public Pipeline {
            req(name, "name"); req(pseudonymSalt, "pseudonymSalt"); req(pseudonymPrefix, "pseudonymPrefix");
            if (origin == null || age == null || temporal == null || geo == null || standardRules == null) throw new PipelineValidationException("origin, age, temporal and geo strategies and standard rules are required");
            description = description == null ? "" : description;
            customRules = customRules == null ? List.of() : List.copyOf(customRules);
            if (customRules.stream().map(CustomRule::id).distinct().count() != customRules.size()) throw new PipelineValidationException("custom rule ids must be unique");
        }

        public boolean retired() { return retiredAt != null; }

        /** Built-in origins are protected exactly as in TypeScript (only custom pipelines could be deleted). */
        public Pipeline retire(Instant at) {
            if (origin != Origin.CUSTOM) throw new PipelineValidationException("built-in pipelines cannot be retired");
            if (retired()) throw new PipelineValidationException("the pipeline is already retired");
            return new Pipeline(id, name, description, origin, pseudonymSalt, pseudonymPrefix, age, temporal, geo, standardRules, customRules, createdByActor, createdAt, at, at, version);
        }
    }
}
