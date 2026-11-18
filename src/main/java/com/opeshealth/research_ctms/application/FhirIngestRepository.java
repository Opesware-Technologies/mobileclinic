package com.opeshealth.research_ctms.application;

import com.opeshealth.research_ctms.domain.FhirDispenseIngest.Dispense;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port for FHIR ingested dispensations and the dead-letter queue (V56000). */
public interface FhirIngestRepository {
    record DeadLetter(String id, String facilityId, Instant receivedAt, String sourceActor, List<String> errors, int payloadBytes, String status, Instant resolvedAt, String resolvedBy, long version) {}

    Set<String> knownExternalKeys(String tenantId, Set<String> keys);

    /** Inserts when the external key is not yet known; false when it was (idempotent skip, also under a concurrent insert). */
    boolean insertDispense(String tenantId, String id, String facilityId, Dispense d, String actor, Instant at);

    void insertDeadLetter(String tenantId, String id, String facilityId, Instant at, String actor, List<String> errors, String rawPayloadJson);

    List<DeadLetter> deadLetters(String tenantId, String status, String afterId, int limit);

    Optional<DeadLetter> findDeadLetter(String tenantId, String id);

    /** The stored payload of a pending entry (JSON text), empty when none is retained. */
    Optional<String> pendingPayload(String tenantId, String id);

    /** pending_replay -> replayed|dismissed, clearing the payload; false when the entry was no longer pending. */
    boolean resolveDeadLetter(String tenantId, String id, String status, String actor, Instant at);
}
