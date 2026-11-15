package com.opeshealth.platform.application.formengine;

import com.opeshealth.platform.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The one shared generic-form engine kernel (D560): the answers/text/role/facility/clock checks that the four generic form engines
 * (platform forms, platform records, specialty forms, specialty clinic forms) used to each carry a copy of. Every engine keeps its own
 * routes, error type, messages and limits; it passes them in, so behaviour is unchanged. No clinical rule lives here.
 */
public final class FormEngine {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Messages an engine reports for answers that fail shape checks. {@code tooDeep} is used only when a depth limit is given. */
    public record AnswerMessages(String notObject, String notJson, String tooLarge, String tooDeep) {}

    private FormEngine() {}

    /** Answers given as a JSON node: null → "{}", must be an object, optional depth limit (0 = none), character limit. */
    public static String objectAnswers(JsonNode n, int maxChars, int maxDepth, AnswerMessages m, Function<String, RuntimeException> invalid) {
        if (n == null || n.isNull()) return "{}";
        if (!n.isObject()) throw invalid.apply(m.notObject());
        if (maxDepth > 0 && depth(n) > maxDepth) throw invalid.apply(m.tooDeep());
        String s;
        try { s = JSON.writeValueAsString(n); } catch (JacksonException e) { throw invalid.apply(m.notJson()); }
        if (s.length() > maxChars) throw invalid.apply(m.tooLarge());
        return s;
    }

    /** Answers given as a map: null → "{}", keys non-blank and at most 100 chars, UTF-8 byte limit. */
    public static String mapAnswers(Map<String, Object> answers, int maxBytes, String badKey, String tooLarge, Function<String, RuntimeException> invalid) {
        if (answers == null) return "{}";
        for (String k : answers.keySet()) if (k == null || k.isBlank() || k.length() > 100) throw invalid.apply(badKey);
        String json = JSON.writeValueAsString(answers);
        if (json.getBytes(StandardCharsets.UTF_8).length > maxBytes) throw invalid.apply(tooLarge);
        return json;
    }

    public static int depth(JsonNode n) {
        int d = 0;
        if (n.isContainer()) for (JsonNode c : n.values()) d = Math.max(d, depth(c));
        return n.isContainer() ? d + 1 : 0;
    }

    /** Blank → null; otherwise trimmed and length-checked. */
    public static String trimmedText(String v, int max, String tooLong, Function<String, RuntimeException> invalid) {
        if (v == null || v.isBlank()) return null;
        String t = v.trim();
        if (t.length() > max) throw invalid.apply(tooLong);
        return t;
    }

    public static Instant now(Clock clock) { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    public static void requireRole(TenantContext ctx, Set<String> allowed, RuntimeException denied) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw denied;
    }

    public static void requireFacility(TenantContext ctx, String facilityId, RuntimeException denied) {
        if (!ctx.canAccessFacility(facilityId)) throw denied;
    }
}
