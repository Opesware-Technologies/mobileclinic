package com.opeshealth.patient_access.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port for duplicate candidates and merge-request records. Runs inside a tenant-scoped transaction (RLS). Requests and decisions are insert-only. */
public interface DuplicateRepository {
    /** One side of a pair. */
    record Side(String id, String facilityId, String clinicNumber, String fullName) {}

    record Candidate(Side a, Side b, List<String> matchedFields) {}

    /** Unarchived pairs matching by the ported rule where BOTH patients are inside {@code facilityScope}; a.id &lt; b.id; ordered by (a.id, b.id). */
    List<Candidate> candidates(String tenantId, Set<String> facilityScope, String afterA, String afterB, int limit);

    record Request(String id, String facilityId, Side a, Side b, List<String> matchedFields, String reason, String requestedBy, Instant requestedAt,
                   String status, String decidedBy, Instant decidedAt, String decisionNote) {}

    Optional<Request> findRequest(String tenantId, String id);

    /** @return false when the pair already has a request (unique index). */
    boolean insertRequest(String tenantId, String id, String facilityId, String patientA, String patientB, List<String> matchedFields, String reason,
                          String actor, Instant at);

    /** @return false when the request was already decided. */
    boolean insertDecision(String tenantId, String requestId, String decision, String actor, String note, Instant at);

    /** Newest first; only requests whose two patients are both inside the scope. {@code status} null = all. */
    List<Request> listRequests(String tenantId, Set<String> facilityScope, String status, String afterId, int limit);

    void publish(String tenantId, String facilityId, String aggregateId, String type, String payloadJson);
}
