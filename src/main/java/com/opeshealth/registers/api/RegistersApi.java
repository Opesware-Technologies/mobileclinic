package com.opeshealth.registers.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.registers.application.RegistersException;
import com.opeshealth.registers.application.RegistersException.Kind;

/** Shared gate: verified tenant context + per-tenant flag api.&lt;module&gt; (default OFF => 404). */
abstract class RegistersApi {
    private final TenantFeatureFlags flags;
    private final String flag;

    RegistersApi(TenantFeatureFlags flags, String flag) { this.flags = flags; this.flag = flag; }

    TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, flag)) throw new RegistersException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }

    static String requireKey(String key) {
        if (key == null || key.isBlank()) throw new RegistersException(Kind.INVALID, "Idempotency-Key header is required");
        return key;
    }
}
