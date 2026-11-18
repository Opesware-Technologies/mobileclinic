package com.opeshealth.platform.application;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

/**
 * Resolves a SECRET REFERENCE to its value at the moment of use. Configuration only ever carries the reference, never the secret:
 * {@code env:NAME} reads the process environment, {@code file:/path} reads a mounted secret file (Kubernetes / Docker secrets style, trailing newline trimmed).
 * Anything else is rejected, so a pasted literal secret in configuration fails closed instead of being used.
 */
public final class SecretReferences {
    private SecretReferences() {}

    public static Optional<String> resolve(String reference) { return resolve(reference, System.getenv()); }

    public static Optional<String> resolve(String reference, Map<String, String> env) {
        if (reference == null || reference.isBlank()) return Optional.empty();
        String ref = reference.trim();
        try {
            if (ref.startsWith("env:")) {
                String v = env.get(ref.substring(4));
                return v == null || v.isBlank() ? Optional.empty() : Optional.of(v);
            }
            if (ref.startsWith("file:")) {
                String v = Files.readString(Path.of(ref.substring(5)), StandardCharsets.UTF_8).strip();
                return v.isEmpty() ? Optional.empty() : Optional.of(v);
            }
        } catch (java.io.IOException | RuntimeException e) {
            return Optional.empty();
        }
        throw new IllegalArgumentException("a secret reference must start with env: or file:");
    }
}
