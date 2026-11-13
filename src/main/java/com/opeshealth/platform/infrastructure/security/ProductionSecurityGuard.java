package com.opeshealth.platform.infrastructure.security;

import java.util.Set;

/** Fails startup if header auth is enabled outside demo/test environments. */
public final class ProductionSecurityGuard {
    private static final Set<String> HEADER_AUTH_ENVS = Set.of("demo", "test", "local");
    private ProductionSecurityGuard() {}

    public static void check(SecurityProperties p) {
        if (p.headerAuthEnabled() && !HEADER_AUTH_ENVS.contains(p.environment())) {
            throw new IllegalStateException("Header authentication is forbidden in environment  + p.environment() + ");
        }
    }
}
