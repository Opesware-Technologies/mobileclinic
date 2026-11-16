package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.Map;

/**
 * Port every rule consults in the SERVICE layer to learn which policy version is in force for the tenant. {@code params == null} means "the default": the module
 * runs its legacy-ported values (version 0). A missing wiring is the default too, so a service built by hand behaves exactly as before.
 */
public interface RulePolicies {
    String DEFAULT_LABEL = RuleFamilyDefinition.LEGACY_LABEL;

    /** @param versionNo 0 = the default legacy-ported policy; otherwise the tenant's approved version number */
    record Policy(String family, int versionNo, String label, Map<String, Object> params) {
        public boolean isDefault() { return params == null; }
        public static Policy defaultFor(String family) { return new Policy(family, 0, DEFAULT_LABEL, null); }
    }

    /** The policy in force for the tenant right now (latest approved version whose effective time has been reached, else the default). */
    default Policy resolve(TenantContext ctx, String family) { return resolve(ctx, family, Instant.now()); }

    Policy resolve(TenantContext ctx, String family, Instant at);

    /** Always the default: the value services start with until a real implementation is wired. */
    RulePolicies LEGACY = (ctx, family, at) -> Policy.defaultFor(family);
}
