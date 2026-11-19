package com.opeshealth.patient_access.application.mobile;

import java.time.Instant;
import java.util.Optional;

/** Port: QR wristband codes (patient_access.patient_wristband). Every call runs inside a tenant-bound transaction (forced RLS); the tenant is also in every predicate. */
public interface WristbandRepository {
    record Wristband(String code, String patientId, String facilityId, String issuedBy, Instant issuedAt, Instant revokedAt, String revokedBy) {
        public boolean active() { return revokedAt == null; }
    }

    Optional<Wristband> find(String tenantId, String code);

    /** Revokes the patient's active code, if any; returns how many were revoked (0 or 1). */
    int revokeActive(String tenantId, String patientId, String actor, Instant at);

    void insert(String tenantId, Wristband w);
}
