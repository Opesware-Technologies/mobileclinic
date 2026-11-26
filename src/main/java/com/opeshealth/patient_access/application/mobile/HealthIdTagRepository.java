package com.opeshealth.patient_access.application.mobile;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** NFC health ID tags (patient_access.health_id_tag). Calls run inside the caller's tenant transaction. */
public interface HealthIdTagRepository {
    record Tag(String id, String healthIdRef, String keyId, String patientId, String facilityId, String issuedBy, Instant issuedAt, Instant expiresAt,
               Instant revokedAt, String revokedBy, String revokeReason, long version) {
        public boolean active() { return revokedAt == null; }
        public boolean expired(Instant now) { return expiresAt != null && !now.isBefore(expiresAt); }
    }

    Optional<Tag> find(String tenantId, String id);
    Optional<Tag> findByRef(String tenantId, String healthIdRef);
    void insert(String tenantId, Tag tag);
    /** Revokes the patient's active tag(s) (reason replaced); returns the count. */
    int revokeActive(String tenantId, String patientId, String actor, Instant at);
    /** Optimistic revoke; false when the version moved or the tag is already revoked. */
    boolean revoke(String tenantId, String id, String actor, Instant at, String reason, long expectedVersion);
    /** Newest first; keyset after (issuedAt, id) when given. */
    List<Tag> forPatient(String tenantId, String patientId, Instant afterIssuedAt, String afterId, int limit);
}
