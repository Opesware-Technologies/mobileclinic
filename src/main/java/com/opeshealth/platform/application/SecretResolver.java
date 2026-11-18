package com.opeshealth.platform.application;

/**
 * Resolves a secret REFERENCE (a name, as stored on a gateway configuration) to its value. Credentials are never stored in code, configuration rows or tests:
 * the only production implementation reads the process environment (a secret manager injects it). Fails closed: an unknown reference is an error, never a default.
 */
@FunctionalInterface
public interface SecretResolver {
    /** @throws IllegalStateException when the reference is unknown or empty; the message names the reference, never a value */
    String resolve(String reference);

    /** Environment-variable backed resolver: the reference is the variable name. */
    static SecretResolver environment() {
        return ref -> {
            String v = ref == null ? null : System.getenv(ref);
            if (v == null || v.isBlank()) throw new IllegalStateException("secret reference '" + ref + "' is not set in the environment");
            return v;
        };
    }
}
