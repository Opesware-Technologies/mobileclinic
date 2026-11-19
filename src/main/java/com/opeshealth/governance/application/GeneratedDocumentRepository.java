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

    /** What a public verifier may learn about one code: no patient data. */
    record Verification(String templateType, String issuedDate, Instant createdAt, boolean voided, String facilityName, String organisationName, String contentSha256, boolean digestOk) {}

    /** Cross-tenant lookup by verification code via the narrow SECURITY DEFINER path; empty when unknown or ambiguous. */
    Optional<Verification> verify(String code);

    boolean voidDocument(String tenantId, String id, Instant at, String actor, String reason, long expectedVersion);
}
