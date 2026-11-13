package com.opeshealth.public_health.api;

import com.opeshealth.public_health.application.PublicHealthException;
import com.opeshealth.public_health.application.PublicHealthException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;

/** Shared gate: verified tenant context + per-tenant flag {@code api.public_health} (default OFF => 404). */
abstract class PublicHealthApi {
    static final String FLAG = "api.public_health";
    private final TenantFeatureFlags flags;

    PublicHealthApi(TenantFeatureFlags flags) { this.flags = flags; }

    TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new PublicHealthException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }

    static String requireKey(String key) {
        if (key == null || key.isBlank()) throw new PublicHealthException(Kind.INVALID, "Idempotency-Key header is required");
        return key;
    }

    static <E> E parse(String v, java.util.function.Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException e) { throw new PublicHealthException(Kind.INVALID, "invalid " + what); }
    }
}
