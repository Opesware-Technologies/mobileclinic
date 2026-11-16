package com.opeshealth.governance.api;

import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;

/** Gate for the typed-pack modules that live in governance: verified tenant context + the module's own per-tenant flag (default OFF => 404). */
abstract class TypedModuleApi {
    private final TenantFeatureFlags flags;
    private final String flag;

    TypedModuleApi(TenantFeatureFlags flags, String flag) { this.flags = flags; this.flag = flag; }

    TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, flag)) throw new GovernanceException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static Long cursor(String c) {
        if (c == null || c.isBlank()) return null;
        try { return Long.parseLong(c); } catch (NumberFormatException e) { throw new GovernanceException(Kind.INVALID, "invalid cursor"); }
    }

    static String requireKey(String key) {
        if (key == null || key.isBlank()) throw new GovernanceException(Kind.INVALID, "Idempotency-Key header is required");
        return key;
    }
}
