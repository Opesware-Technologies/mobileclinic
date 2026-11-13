package com.opeshealth.platform.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;

/** Shared-kernel port over {@code platform.idempotency_keys} (tenant-scoped by RLS): an offline retry with the same key must return the original result. */
public interface IdempotencyKeys {
    record Prior(String requestHash, String resultId) {}

    Optional<Prior> find(String tenantId, String key);

    void remember(String tenantId, String key, String requestHash, String resultId);

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
