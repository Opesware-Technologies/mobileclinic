package com.opeshealth.diagnostics.api;

import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.DiagnosticsException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;

/** Shared gate: verified tenant context + per-tenant flag {@code api.diagnostics} (default OFF => 404). */
abstract class DiagnosticsApi {
    static final String FLAG = "api.diagnostics";
    private final TenantFeatureFlags flags;

    DiagnosticsApi(TenantFeatureFlags flags) { this.flags = flags; }

    TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new DiagnosticsException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }

    static String requireKey(String key) {
        if (key == null || key.isBlank()) throw new DiagnosticsException(Kind.INVALID, "Idempotency-Key header is required");
        return key;
    }

    static <E> E parse(String v, java.util.function.Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException e) { throw new DiagnosticsException(Kind.INVALID, "invalid " + what); }
    }
}
