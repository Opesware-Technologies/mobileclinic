package com.opeshealth.research_ctms.domain;

import com.opeshealth.research_ctms.domain.DeidPipelines.Age;
import com.opeshealth.research_ctms.domain.DeidPipelines.CustomRule;
import com.opeshealth.research_ctms.domain.DeidPipelines.Geo;
import com.opeshealth.research_ctms.domain.DeidPipelines.Pipeline;
import com.opeshealth.research_ctms.domain.DeidPipelines.RuleType;
import com.opeshealth.research_ctms.domain.DeidPipelines.Scope;
import com.opeshealth.research_ctms.domain.DeidPipelines.StandardRules;
import com.opeshealth.research_ctms.domain.DeidPipelines.Temporal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HIPAA Safe Harbor de-identification of the patient cohort with the configured pipeline. Faithful port of the executable parts of the TypeScript clinicalDeidentifierService
 * (scrubFreeTextWithPipeline, applyCustomStringRules, formatAgeByStrategy, formatGeoByStrategy, formatTemporalFields, applyCustomRulesToRecordObject and the patients branch of
 * runConfigurableBatchPipeline), proved by golden vectors generated from the real TypeScript (deidExportGolden.test.ts). Pure: no clock, no random, no I/O.
 *
 * <p>Differences from the TypeScript (each a defect there, D135): dates use UTC (TypeScript read the server's local zone); there is no hard-coded salt fallback (a salt is mandatory);
 * a missing registration date is rejected instead of being replaced by 2026-01-01; the structured free-text fields of a patient (allergies, chronic conditions) are scrubbed with the
 * standard detectors too (TypeScript passed them through raw); a custom regex runs under a character budget so a catastrophic pattern cannot hang the worker.
 */
public final class DeidEngine {
    private DeidEngine() {}

    /** A source patient as the export reads it (synthetic in tests); the cohort never leaves this record's fields except through {@link #cohort}. */
    public record SourcePatient(String id, String facilityId, String clinicNumber, String nationalHealthId, String fullName, int ageYears, String gender, String phone, String village, String region, String healthDistrict,
                                String emergencyContact, List<String> knownAllergies, List<String> chronicConditions, Instant registeredAt) {
        public SourcePatient {
            if (id == null || id.isBlank()) throw new DeidPipelines.PipelineValidationException("patient id is required");
            if (registeredAt == null) throw new DeidPipelines.PipelineValidationException("patient " + id + " has no registration date; TypeScript invented 2026-01-01");
            knownAllergies = knownAllergies == null ? List.of() : List.copyOf(knownAllergies);
            chronicConditions = chronicConditions == null ? List.of() : List.copyOf(chronicConditions);
        }
    }

    /** Result of de-identifying a cohort. {@code records} are ordered maps with the TypeScript key order; {@code standardHits}/{@code customHits} are in rule order. */
    public record Cohort(List<Map<String, Object>> records, List<String> sourceFacilityIds, Map<String, Long> standardHits, Map<String, Long> customHits, long fieldsSuppressedOrHashed, long structuredTextRedactions) {
        public long totalStandard() { return standardHits.values().stream().mapToLong(Long::longValue).sum(); }
        public long totalCustom() { return customHits.values().stream().mapToLong(Long::longValue).sum(); }
    }

    /** A custom rule consumed more characters than the budget allows (a pattern prone to catastrophic backtracking). */
    public static class RuleBudgetExceededException extends RuntimeException {
        public RuleBudgetExceededException(String ruleName) { super("custom rule '" + ruleName + "' exceeded the matching budget"); }
    }

    // ---- pseudonyms --------------------------------------------------------------------------------------------------------
    /** HMAC-SHA256 token {@code PREFIX-HEX}; identical to TypeScript generatePseudonymToken for an explicit salt. */
    public static String token(String prefix, String id, String salt) { return StudyPseudonymizer.token(prefix, id, salt); }

    // ---- age / geography / time ---------------------------------------------------------------------------------------------
    public static String ageBand(int age, Age strategy, boolean clampOver89) {
        if (strategy == Age.SUPPRESS_AGE) return "[AGE_SUPPRESSED]";
        if (clampOver89 && age >= 90) return "90+";
        int a = Math.max(age, 0);
        if (strategy == Age.DECADE_10YR_90PLUS) {
            int lower = a / 10 * 10;
            return lower + "-" + (lower + 9);
        }
        if (strategy == Age.BROAD_LIFECYCLE_STRATA) {
            if (a < 18) return "Pediatric (<18)";
            if (a < 65) return "Adult (18-64)";
            return a >= 90 ? "Geriatric (90+)" : "Senior (65-89)";
        }
        // 5-year Safe Harbor band (calculateSafeHarborAgeBand): everything from 90 up is one category whatever the clamp flag says
        if (a >= 90) return "90+";
        int lower = a / 5 * 5;
        return lower + "-" + (lower + 4);
    }

    public static String geo(String region, Geo strategy) {
        if (strategy == Geo.REDACT_ALL_GEO) return "[GEO_REDACTED]";
        if (strategy == Geo.COUNTRY_ONLY) return "Cameroon (National Aggregate)";
        return region == null || region.isEmpty() ? "Cameroon Administrative Region" : region;
    }

    /** The registration period string of formatTemporalFields (UTC). */
    public static String period(Instant at, Temporal strategy) {
        if (strategy == Temporal.REDACT_ALL_DATES) return "[DATE_REDACTED]";
        ZonedDateTime z = at.atZone(ZoneOffset.UTC);
        int year = z.getYear();
        if (strategy == Temporal.YEAR_ONLY) return String.valueOf(year);
        if (strategy == Temporal.EPI_WEEK) {
            long startMs = ZonedDateTime.of(year, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli();
            long diffDays = Math.floorDiv(at.toEpochMilli() - startMs, 86_400_000L);
            long week = Math.min(52, Math.max(1, (diffDays + 1 + 6) / 7));
            return year + "-W" + String.format("%02d", week);
        }
        return year + "-Q" + ((z.getMonthValue() - 1) / 3 + 1);
    }

    // ---- free-text scrubbing -------------------------------------------------------------------------------------------------
    private static final Pattern EMAIL = Pattern.compile("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,7}\\b");
    private static final Pattern PHONE = Pattern.compile("(?:\\+?237\\s?)?(?:6|2)[0-9]{2}[\\s.-]?[0-9]{2}[\\s.-]?[0-9]{2}[\\s.-]?[0-9]{2}\\b|\\b\\d{3}[-.\\s]\\d{3}[-.\\s]\\d{4}\\b");
    private static final Pattern NATIONAL_ID = Pattern.compile("\\b(?:INS-CMR-[A-Z0-9-]+|CM-[A-Z0-9-]+|CNI\\s?[0-9]{8,12})\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern DATE = Pattern.compile("\\b\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}\\b|\\b\\d{1,2}[-/.]\\d{1,2}[-/.]\\d{2,4}\\b|\\b(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\\s+\\d{1,2}(?:st|nd|rd|th)?,?\\s+\\d{4}\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern TITLE_NAME = Pattern.compile("\\b(?:M\\.|Mme|Mlle|Mr\\.|Mrs\\.|Ms\\.|Dr\\.|Prof\\.|Patient|Pt)\\s+([A-Z][a-z]+(?:\\s+[A-Z][a-z]+)?)\\b");
    private static final Pattern LOCATION = Pattern.compile("\\b(?:Quartier|Village|Rue|Avenue|Boulevard|Bloc)\\s+[A-Za-z0-9\\s-]{3,20}\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Standard detector ids in TypeScript order. */
    public static final List<String> STANDARD_IDS = List.of("std_names", "std_phones", "std_emails", "std_dates", "std_national_ids", "std_locations", "std_age_clamp");

    public record Scrubbed(String text, Map<String, Long> standardMatches) {}

    private static String replace(Pattern p, String text, String replacement, IntConsumer onMatch) {
        Matcher m = p.matcher(text);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (m.find()) {
            sb.append(text, last, m.start()).append(replacement);
            last = m.end();
            onMatch.accept(1);
        }
        return last == 0 && sb.isEmpty() ? text : sb.append(text, last, text.length()).toString();
    }

    /** The standard (non-custom) part of scrubFreeTextWithPipeline, in the TypeScript order: emails, phones, national ids, dates, names (patient name parts then titles), locations. */
    public static Scrubbed scrubStandard(String raw, StandardRules std, String nameHint) {
        Map<String, Long> hits = new LinkedHashMap<>();
        for (String id : List.of("std_emails", "std_phones", "std_national_ids", "std_dates", "std_names", "std_locations")) hits.put(id, 0L);
        if (raw == null || raw.isEmpty()) return new Scrubbed("", ordered(hits));
        String text = raw;
        if (std.scrubEmails()) text = replace(EMAIL, text, "[EMAIL_REDACTED]", n -> hits.merge("std_emails", 1L, Long::sum));
        if (std.scrubPhones()) text = replace(PHONE, text, "[PHONE_REDACTED]", n -> hits.merge("std_phones", 1L, Long::sum));
        if (std.scrubNationalIds()) text = replace(NATIONAL_ID, text, "[NATIONAL_ID_REDACTED]", n -> hits.merge("std_national_ids", 1L, Long::sum));
        if (std.scrubDates()) text = replace(DATE, text, "[DATE_REDACTED]", n -> hits.merge("std_dates", 1L, Long::sum));
        if (std.scrubNames()) {
            if (nameHint != null && nameHint.trim().length() > 2) {
                for (String part : nameHint.split("\\s+")) {
                    if (part.length() <= 2) continue;
                    text = replace(Pattern.compile("\\b" + Pattern.quote(part) + "\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE), text, "[NAME_REDACTED]", n -> hits.merge("std_names", 1L, Long::sum));
                }
            }
            text = replace(TITLE_NAME, text, "[NAME_REDACTED]", n -> hits.merge("std_names", 1L, Long::sum));
        }
        if (std.scrubLocations()) text = replace(LOCATION, text, "[LOCATION_REDACTED]", n -> hits.merge("std_locations", 1L, Long::sum));
        return new Scrubbed(text, ordered(hits));
    }

    private static Map<String, Long> ordered(Map<String, Long> hits) {
        Map<String, Long> out = new LinkedHashMap<>();
        for (String id : STANDARD_IDS) if (hits.containsKey(id)) out.put(id, hits.get(id));
        return out;
    }

    public record CustomApplied(String text, Map<String, Long> hitsByRule) {}

    /** applyCustomStringRules: enabled regex and keyword_list rules whose scope is 'all' or the given context. */
    public static CustomApplied applyCustomStringRules(String input, List<CustomRule> rules, Scope context) {
        String text = input;
        Map<String, Long> hits = new LinkedHashMap<>();
        for (CustomRule rule : rules) {
            if (!rule.enabled()) continue;
            if (rule.scope() != Scope.ALL && rule.scope() != context) continue;
            String replacement = rule.replacement() == null || rule.replacement().isEmpty() ? "[CUSTOM_REDACTED]" : rule.replacement();
            int flags = rule.caseSensitive() ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
            if (rule.ruleType() == RuleType.REGEX && !rule.pattern().isBlank()) {
                text = replaceBudgeted(Pattern.compile(rule.pattern(), flags), text, replacement, rule, hits);
            } else if (rule.ruleType() == RuleType.KEYWORD_LIST && !rule.pattern().isBlank()) {
                for (String kw : rule.pattern().split("[\\n,;]+")) {
                    String k = kw.trim();
                    if (k.isEmpty()) continue;
                    text = replaceBudgeted(Pattern.compile(Pattern.quote(k), flags), text, replacement, rule, hits);
                }
            }
        }
        return new CustomApplied(text, hits);
    }

    private static final long MATCH_BUDGET = 5_000_000L;

    private static String replaceBudgeted(Pattern p, String text, String replacement, CustomRule rule, Map<String, Long> hits) {
        Matcher m = p.matcher(new Budgeted(text, rule.name()));
        StringBuilder sb = new StringBuilder();
        int last = 0;
        boolean any = false;
        while (m.find()) {
            any = true;
            sb.append(text, last, m.start()).append(replacement);
            last = m.end();
            hits.merge(rule.id(), 1L, Long::sum);
            // JavaScript advances past an empty match; so does Matcher.find()
        }
        return any ? sb.append(text, last, text.length()).toString() : text;
    }

    private static final class Budgeted implements CharSequence {
        private final String s;
        private final String rule;
        private long used;

        Budgeted(String s, String rule) { this.s = s; this.rule = rule; }

        @Override public int length() { return s.length(); }
        @Override public char charAt(int i) {
            if (++used > MATCH_BUDGET) throw new RuleBudgetExceededException(rule);
            return s.charAt(i);
        }
        @Override public CharSequence subSequence(int a, int b) { return s.subSequence(a, b); }
        @Override public String toString() { return s; }
    }

    // ---- custom rules over a structured record ---------------------------------------------------------------------------------
    private static final class Tracker {
        final Map<String, Long> hits = new LinkedHashMap<>();
        long suppressedOrHashed;
    }

    /** String(val) as JavaScript renders it for the values a record can hold. */
    static String js(Object v) {
        if (v == null) return "";
        if (v instanceof List<?> l) {
            List<String> parts = new ArrayList<>();
            for (Object o : l) parts.add(js(o));
            return String.join(",", parts);
        }
        if (v instanceof Map<?, ?>) return "[object Object]";
        return String.valueOf(v);
    }

    private static Map<String, Object> applyRecordRules(Map<String, Object> obj, Pipeline cfg, Tracker t) {
        Map<String, Object> clone = new LinkedHashMap<>();
        List<CustomRule> structural = cfg.customRules().stream().filter(r -> r.enabled() && (r.ruleType() == RuleType.FIELD_SUPPRESS || r.ruleType() == RuleType.HASH_PSEUDONYMIZE)).toList();
        for (Map.Entry<String, Object> e : obj.entrySet()) {
            String key = e.getKey();
            Object val = e.getValue();
            CustomRule matched = null;
            for (CustomRule r : structural) {
                String target = r.pattern().trim();
                if (target.isEmpty()) continue;
                if (r.caseSensitive() ? key.equals(target) : key.toLowerCase(Locale.ROOT).equals(target.toLowerCase(Locale.ROOT))) { matched = r; break; }
            }
            if (matched != null) {
                t.hits.merge(matched.id(), 1L, Long::sum);
                t.suppressedOrHashed++;
                if (matched.ruleType() == RuleType.FIELD_SUPPRESS) {
                    if (matched.replacement().trim().equalsIgnoreCase("DELETE_KEY")) continue;
                    clone.put(key, matched.replacement().isEmpty() ? "[SUPPRESSED]" : matched.replacement());
                    continue;
                }
                clone.put(key, token(cfg.pseudonymPrefix() + "-CUSTOM", key + ":" + js(val), cfg.pseudonymSalt()));
                continue;
            }
            if (val instanceof String s) {
                clone.put(key, structured(s, cfg, t));
            } else if (val instanceof List<?> l) {
                List<Object> out = new ArrayList<>();
                for (Object item : l) {
                    if (item instanceof String s) out.add(structured(s, cfg, t));
                    else if (item instanceof Map<?, ?> m) out.add(applyRecordRules(castMap(m), cfg, t));
                    else out.add(item);
                }
                clone.put(key, out);
            } else if (val instanceof Map<?, ?> m) {
                clone.put(key, applyRecordRules(castMap(m), cfg, t));
            } else {
                clone.put(key, val);
            }
        }
        return clone;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> m) { return (Map<String, Object>) m; }

    private static String structured(String s, Pipeline cfg, Tracker t) {
        CustomApplied r = applyCustomStringRules(s, cfg.customRules(), Scope.STRUCTURED_FIELDS);
        r.hitsByRule().forEach((id, n) -> { if (n > 0) t.hits.merge(id, n, Long::sum); });
        return r.text();
    }

    // ---- the cohort ------------------------------------------------------------------------------------------------------------
    /**
     * De-identifies the patient cohort exactly as the patients branch of runConfigurableBatchPipeline: pseudonymised subject token, age band, gender, region/geo strategy, allergies and conditions, registration period
     * and pipeline id, then the custom rules. Direct identifiers (name, phone, clinic number, national id, village, district, emergency contact) are never copied into a record.
     */
    public static Cohort cohort(List<SourcePatient> patients, Pipeline cfg) {
        StandardRules std = cfg.standardRules();
        Map<String, Long> standard = new LinkedHashMap<>();
        for (String id : STANDARD_IDS) standard.put(id, 0L);
        Tracker tracker = new Tracker();
        for (CustomRule r : cfg.customRules()) tracker.hits.put(r.id(), 0L);
        long structuredRedactions = 0;
        List<Map<String, Object>> out = new ArrayList<>();
        List<String> facilities = new ArrayList<>();
        for (SourcePatient p : patients) {
            if (std.scrubNames() && notEmpty(p.fullName())) standard.merge("std_names", 1L, Long::sum);
            if (std.scrubPhones() && notEmpty(p.phone())) standard.merge("std_phones", 1L, Long::sum);
            if (std.scrubNationalIds() && notEmpty(p.nationalHealthId())) standard.merge("std_national_ids", 1L, Long::sum);
            if (std.scrubLocations() && (notEmpty(p.village()) || notEmpty(p.healthDistrict()))) standard.merge("std_locations", 1L, Long::sum);
            if (std.clampOver89() && p.ageYears() >= 90) standard.merge("std_age_clamp", 1L, Long::sum);

            Map<String, Object> base = new LinkedHashMap<>();
            base.put("researchSubjectToken", token(cfg.pseudonymPrefix(), p.id(), cfg.pseudonymSalt()));
            base.put("ageBand", ageBand(p.ageYears(), cfg.age(), std.clampOver89()));
            base.put("gender", p.gender());
            base.put("region", geo(p.region(), cfg.geo()));
            List<String> allergies = new ArrayList<>();
            for (String a : p.knownAllergies()) {
                Scrubbed s = scrubStandard(a, std, p.fullName());
                structuredRedactions += s.standardMatches().values().stream().mapToLong(Long::longValue).sum();
                allergies.add(s.text());
            }
            List<String> conditions = new ArrayList<>();
            for (String c : p.chronicConditions()) {
                Scrubbed s = scrubStandard(c, std, p.fullName());
                structuredRedactions += s.standardMatches().values().stream().mapToLong(Long::longValue).sum();
                conditions.add(s.text());
            }
            base.put("knownAllergies", allergies);
            base.put("chronicConditions", conditions);
            base.put("cohortRegistrationPeriod", period(p.registeredAt(), cfg.temporal()));
            base.put("pipelineId", cfg.id());
            out.add(applyRecordRules(base, cfg, tracker));
            facilities.add(p.facilityId());
        }
        return new Cohort(out, facilities, standard, tracker.hits, tracker.suppressedOrHashed, structuredRedactions);
    }

    private static boolean notEmpty(String s) { return s != null && !s.isEmpty(); }

    /** Identifier tokens that must not appear anywhere in a payload: the strings of the direct identifiers of the source patients. */
    public static Set<String> identifierNeedles(List<SourcePatient> patients) {
        Set<String> needles = new java.util.LinkedHashSet<>();
        for (SourcePatient p : patients) {
            for (String v : new String[] {p.fullName(), p.phone(), p.clinicNumber(), p.nationalHealthId(), p.village(), p.healthDistrict(), p.emergencyContact()}) {
                if (v != null && v.trim().length() >= 3) needles.add(v.trim());
            }
            if (p.fullName() != null) for (String part : p.fullName().split("\\s+")) if (part.length() >= 4) needles.add(part);
        }
        return needles;
    }
}
