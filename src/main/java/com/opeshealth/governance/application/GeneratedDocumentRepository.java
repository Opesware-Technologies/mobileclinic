package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceRepository.Page;
import com.opeshealth.governance.domain.GeneratedDocuments.Document;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/** Persistence port of generated documents (RLS-scoped; insert and void only, never delete). */
public interface GeneratedDocumentRepository {
    void insert(String tenantId, Document d);

    Optional<Document> find(String tenantId, String id);

    Page<Document> list(String tenantId, String patientId, boolean includeVoided, Set<String> facilityScope, String cursor, int limit);

    boolean voidDocument(String tenantId, String id, Instant at, String actor, String reason, long expectedVersion);
}
