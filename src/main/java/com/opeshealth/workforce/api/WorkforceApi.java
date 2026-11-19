package com.opeshealth.workforce.api;

import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;

/** Shared gate: verified tenant context + per-tenant flag {@code api.workforce} (default OFF => 404). */
abstract class WorkforceApi {
    static final String FLAG = "api.workforce";
    private final TenantFeatureFlags flags;

    WorkforceApi(TenantFeatureFlags flags) { this.flags = flags; }

    TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new WorkforceException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    /** Role first, then the flag gate: callers check this BEFORE reading the raw body, so a wrong role gets 403 whatever it sends (malformed JSON included). */
    TenantContext gate(java.util.Set<String> roles) {
        TenantContext ctx = gate();
        if (ctx.roles().stream().noneMatch(roles::contains)) throw new WorkforceException(Kind.FORBIDDEN, "role not permitted");
        return ctx;
    }

    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().disable(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).disable(tools.jackson.databind.DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();

    /** Parses a raw request body read AFTER the role gate. */
    static <T> T read(String raw, Class<T> type) {
        if (raw == null || raw.isBlank()) throw new WorkforceException(Kind.INVALID, "a JSON body is required");
        try {
            T v = JSON.readValue(raw, type);
            if (v == null) throw new WorkforceException(Kind.INVALID, "a JSON body is required");
            return v;
        } catch (WorkforceException e) { throw e; } catch (RuntimeException e) { throw new WorkforceException(Kind.INVALID, "malformed request body"); }
    }

    static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }

    static String requireKey(String key) {
        if (key == null || key.isBlank()) throw new WorkforceException(Kind.INVALID, "Idempotency-Key header is required");
        return key;
    }

    static <E> E parse(String v, java.util.function.Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException e) { throw new WorkforceException(Kind.INVALID, "invalid " + what); }
    }

    static java.time.LocalDate date(String v, String what) {
        if (v == null || v.isBlank()) return null;
        try { return java.time.LocalDate.parse(v); } catch (java.time.format.DateTimeParseException e) { throw new WorkforceException(Kind.INVALID, "invalid " + what); }
    }
}
