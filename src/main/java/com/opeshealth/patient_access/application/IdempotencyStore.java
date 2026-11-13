package com.opeshealth.patient_access.application;

import java.util.Optional;

/** Port over the platform idempotency table (tenant-scoped by RLS). Used so offline retries never create duplicates. */
public interface IdempotencyStore {
    record Prior(String requestHash, String resultId) {}

    Optional<Prior> find(String tenantId, String key);

    void remember(String tenantId, String key, String requestHash, String resultId);

    static String sha256(String s) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
