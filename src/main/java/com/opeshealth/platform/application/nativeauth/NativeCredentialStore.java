package com.opeshealth.platform.application.nativeauth;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Port over platform.native_passkey / platform.native_totp / platform.native_auth_failure. The two *Lookup methods run BEFORE the tenant is known, in their own transaction, through the
 * narrow lookup policies (V60560); every other method must be called inside a tenant-bound transaction (forced RLS).
 */
public interface NativeCredentialStore {
    record Passkey(String tenantId, String passkeyId, String subjectId, String credentialId, String name, byte[] attestedCredentialData, byte[] userHandle,
                   long signCount, boolean uvInitialized, Boolean backupEligible, Boolean backupState, List<String> transports, Instant createdAt,
                   Instant lastUsedAt, Instant revokedAt, long version) {}

    record TotpSecret(String tenantId, String subjectId, byte[] ciphertext, long lastStep) {}

    Optional<Passkey> passkeyLookup(String credentialId);
    Optional<TotpSecret> totpLookup(String subjectId);

    List<Passkey> activePasskeys(String tenantId, String subjectId);
    Optional<Passkey> passkey(String tenantId, String subjectId, String passkeyId);
    void insertPasskey(Passkey p);
    /** Counter and last use; false when the row changed meanwhile (counter must strictly increase unless both are 0). */
    boolean markPasskeyUsed(String tenantId, String passkeyId, long expectedCount, long newCount, Instant at);
    boolean revokePasskey(String tenantId, String subjectId, String passkeyId, long version, String by, Instant at);

    Optional<TotpSecret> totp(String tenantId, String subjectId);
    boolean insertTotp(TotpSecret t, Instant at);
    /** Records the accepted step; false when an equal or later step was already used (replay). */
    boolean advanceTotp(String tenantId, String subjectId, long step);

    /** Failed sign-in attempts of one resolved account (platform.native_auth_failure, V60561); tenant-bound like every write. */
    record Failures(int count, Instant firstAt) {}

    Optional<Failures> failures(String tenantId, String subjectId);
    /** Adds one failure; the window restarts when the stored first failure is before {@code windowStart}. Returns the updated counter. */
    Failures recordFailure(String tenantId, String subjectId, Instant at, Instant windowStart);
    void clearFailures(String tenantId, String subjectId);
}
