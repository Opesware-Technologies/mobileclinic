package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;

/** Public platform API (other modules must not read platform tables). */
public interface TenantFeatureFlags {
    /** Per-tenant AI flag; defaults to false until AI and data-processing terms are signed. */
    boolean aiEnabled(TenantContext ctx);

    /** Generic per-tenant flag (e.g. api.patient_access); absence of a row means OFF. */
    boolean isEnabled(TenantContext ctx, String flag);
}
