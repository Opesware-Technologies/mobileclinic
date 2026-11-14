package com.opeshealth.sandbox.application;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;

/**
 * Hard preconditions for seeding synthetic data. Seeding is OFF unless explicitly enabled, never runs in a production profile or environment
 * (same environment allow-list as the header-auth guard: demo, test, local), and the code refuses regardless of how the bean was wired.
 */
public final class SandboxSeedGuard {
    static final Set<String> ALLOWED_ENVIRONMENTS = Set.of("demo", "test", "local");
    static final Set<String> FORBIDDEN_PROFILES = Set.of("prod", "production", "live");

    private SandboxSeedGuard() {}

    public static final class Refused extends RuntimeException {
        public Refused(String message) { super(message); }
    }

    public static void check(boolean enabled, String environment, Collection<String> activeProfiles) {
        if (!enabled) throw new Refused("sandbox seeding is disabled (set opes.sandbox.seed.enabled=true explicitly)");
        if (environment == null || !ALLOWED_ENVIRONMENTS.contains(environment.toLowerCase(Locale.ROOT))) {
            throw new Refused("sandbox seeding refuses to run in environment '" + environment + "' (allowed: " + ALLOWED_ENVIRONMENTS + ")");
        }
        for (String p : activeProfiles == null ? Set.<String>of() : activeProfiles) {
            if (FORBIDDEN_PROFILES.contains(p.toLowerCase(Locale.ROOT))) throw new Refused("sandbox seeding never runs in the '" + p + "' profile");
        }
    }
}
