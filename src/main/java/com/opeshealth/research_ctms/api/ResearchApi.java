package com.opeshealth.research_ctms.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import java.time.Instant;

/** Shared gate: verified tenant context + per-tenant flag {@code api.research_ctms} (default OFF => 404). */
abstract class ResearchApi {
    static final String FLAG = "api.research_ctms";
    private final TenantFeatureFlags flags;

    ResearchApi(TenantFeatureFlags flags) { this.flags = flags; }

    TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new ResearchException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }

    static String requireKey(String key) {
        if (key == null || key.isBlank()) throw new ResearchException(Kind.INVALID, "Idempotency-Key header is required");
        return key;
    }

    static <E> E parse(String v, java.util.function.Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException e) { throw new ResearchException(Kind.INVALID, "invalid " + what); }
    }

    static <E> java.util.Set<E> parseAll(java.util.List<String> v, java.util.function.Function<String, E> f, String what) {
        if (v == null) return null;
        java.util.Set<E> out = new java.util.LinkedHashSet<>();
        for (String s : v) out.add(parse(s, f, what));
        return out;
    }

    static Instant instant(String v, String what) {
        if (v == null || v.isBlank()) return null;
        try { return Instant.parse(v); } catch (java.time.format.DateTimeParseException e) { throw new ResearchException(Kind.INVALID, "invalid " + what + " (expected an ISO-8601 instant)"); }
    }
}
