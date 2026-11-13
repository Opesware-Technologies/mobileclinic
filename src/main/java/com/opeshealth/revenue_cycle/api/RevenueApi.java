package com.opeshealth.revenue_cycle.api;

import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;

/** Shared gate: verified tenant context + per-tenant flag {@code api.revenue_cycle} (default OFF => 404). */
abstract class RevenueApi {
    static final String FLAG = "api.revenue_cycle";
    private final TenantFeatureFlags flags;

    RevenueApi(TenantFeatureFlags flags) { this.flags = flags; }

    TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new RevenueException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }

    static String requireKey(String key) {
        if (key == null || key.isBlank()) throw new RevenueException(Kind.INVALID, "Idempotency-Key header is required");
        return key;
    }

    static <E> E parse(String v, java.util.function.Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException e) { throw new RevenueException(Kind.INVALID, "invalid " + what); }
    }

    static java.time.LocalDate date(String v, String what) {
        if (v == null) return null;
        try { return java.time.LocalDate.parse(v); } catch (java.time.format.DateTimeParseException e) { throw new RevenueException(Kind.INVALID, "invalid " + what); }
    }
}
