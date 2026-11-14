package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;

/** Per-tenant module flag check for {@link EntitySyncHandler}s: a change for a module whose API flag is OFF for the tenant is rejected (nothing written), exactly like the REST 404 gate (D121). */
public final class SyncModuleGate {
    private SyncModuleGate() {}

    public static void require(TenantFeatureFlags flags, TenantContext ctx, String flag) {
        if (flags == null || !flags.isEnabled(ctx, flag)) throw new SyncRejectedException("module API not enabled for this tenant");
    }
}
