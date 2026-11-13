package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;

/** Shared gate for the module's controllers: verified tenant context + per-tenant flag {@code api.patient_access} (default OFF => 404). */
abstract class PatientAccessApi {
    static final String FLAG = "api.patient_access";
    private final TenantFeatureFlags flags;

    PatientAccessApi(TenantFeatureFlags flags) { this.flags = flags; }

    TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new PatientAccessException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }
}
