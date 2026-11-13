package com.opeshealth.inpatient_acute.api;

import com.opeshealth.inpatient_acute.application.InpatientException;
import com.opeshealth.inpatient_acute.application.InpatientException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.function.Function;

/** Shared gate: verified tenant context + per-tenant flag {@code api.inpatient_acute} (default OFF => 404). */
abstract class InpatientApi {
    static final String FLAG = "api.inpatient_acute";
    private final TenantFeatureFlags flags;

    InpatientApi(TenantFeatureFlags flags) { this.flags = flags; }

    TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new InpatientException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }

    static String requireKey(String key) {
        if (key == null || key.isBlank()) throw new InpatientException(Kind.INVALID, "Idempotency-Key header is required");
        return key;
    }

    static <E> E parse(String v, Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException e) { throw new InpatientException(Kind.INVALID, "invalid " + what); }
    }
}
