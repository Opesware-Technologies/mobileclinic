package com.opeshealth.outpatient_clinical.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port for the W3 consultation record controls (D1069-D1074); every method runs inside the service's tenant-scoped transaction. */
public interface W3OutpatientRepository {
    record Signature(String encounterId, String signedBy, String signerRole, Instant signedAt) {}
    record Addendum(String id, String encounterId, String facilityId, String patientId, int seq, String kind, String reason, String body, String correctsField, String author, String authorRole, Instant createdAt) {}
    record Access(String id, Instant occurredAt, String actor, String actorRoles, String facilityId, String patientId, String recordType, String recordId, String action) {}
    record AccessPage(List<Access> items, String nextCursor) {}

    void insertSignature(String tenantId, String facilityId, Signature s);
    Optional<Signature> signature(String tenantId, String encounterId);

    /** Locks the encounter's addendum sequence (serialises two addenda of one note) and returns the next number. */
    int nextAddendumSeq(String tenantId, String encounterId);
    void insertAddendum(String tenantId, Addendum a);
    List<Addendum> addenda(String tenantId, String encounterId);

    void log(String tenantId, Access a);
    AccessPage accessLog(String tenantId, String patientId, Set<String> facilityScope, String cursor, int limit);
}
