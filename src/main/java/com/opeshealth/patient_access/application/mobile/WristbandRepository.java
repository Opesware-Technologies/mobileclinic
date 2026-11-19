package com.opeshealth.patient_access.application.mobile;

import java.time.Instant;
import java.util.Optional;

/** Port: QR wristband codes (patient_access.patient_wristband). Every call runs inside a tenant-bound transaction (forced RLS); the tenant is also in every predicate. */
public interface WristbandRepository {
    /** {@code expiresAt} null = no expiry (codes issued before expiry existed). */
    record Wristband(String code, String patientId, String facilityId, String issuedBy, Instant issuedAt, Instant revokedAt, String revokedBy, Instant expiresAt) {
        public Wristband(String code, String patientId, String facilityId, String issuedBy, Instant issuedAt, Instant revokedAt, String revokedBy) {
            this(code, patientId, facilityId, issuedBy, issuedAt, revokedAt, revokedBy, null);
        }
        public boolean active() { return revokedAt == null; }
        public boolean expired(Instant now) { return expiresAt != null && !now.isBefore(expiresAt); }
    }

    Optional<Wristband> find(String tenantId, String code);

    /** Revokes the patient's active code, if any; returns how many were revoked (0 or 1). */
    int revokeActive(String tenantId, String patientId, String actor, Instant at);

    void insert(String tenantId, Wristband w);

    /** S-21: revokes the patient's active code only when it was issued at or before {@code issuedBefore} (discharge). Returns 0 or 1. */
    int revokeActiveIssuedBefore(String tenantId, String patientId, Instant issuedBefore, String actor, Instant at);
}
