package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;

/** Public platform API (other modules must not read platform tables). */
public interface TenantFeatureFlags {
    /** Per-tenant AI flag; defaults to false until AI and data-processing terms are signed. */
    boolean aiEnabled(TenantContext ctx);
}
