package com.opeshealth.platform.infrastructure.security;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/**
 * Fails startup on a configuration that must never serve real data: header auth outside demo/test, and permit-all
 * ({@code opes.security.mode} other than keycloak or firebase) under a production-like Spring profile (threat M32).
 */
public final class ProductionSecurityGuard {
    private static final Set<String> HEADER_AUTH_ENVS = Set.of("demo", "test", "local");
    /** Spring profiles under which the legacy permit-all mode refuses to start. */
    public static final Set<String> STRICT_PROFILES = Set.of("prod", "production", "staging", "preprod");
    private ProductionSecurityGuard() {}

    public static void check(SecurityProperties p) {
        if (p.headerAuthEnabled() && !HEADER_AUTH_ENVS.contains(p.environment())) {
            throw new IllegalStateException("Header authentication is forbidden in environment " + p.environment());
        }
    }

    public static void check(SecurityProperties p, String... activeProfiles) {
        check(p);
        boolean strict = activeProfiles != null && Arrays.stream(activeProfiles).anyMatch(a -> a != null && STRICT_PROFILES.contains(a.toLowerCase(Locale.ROOT)));
        if (strict && !p.jwt()) {
            throw new IllegalStateException("opes.security.mode must be 'keycloak' or 'firebase' under profile " + Arrays.toString(activeProfiles)
                    + ": any other mode is permit-all and must never start in production");
        }
    }
}
