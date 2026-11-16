package com.opeshealth.governance.application;

import com.opeshealth.governance.domain.Signatures.*;
import java.util.List;
import java.util.Optional;

public interface SignatureRepository {
    /** Serialises appends per tenant (advisory transaction lock) and returns the current head hash, or the genesis hash. */
    String lockAndHead(String tenantId);

    void insert(String tenantId, ESignature s);

    Optional<ESignature> find(String tenantId, String id);

    Optional<ESignature> previous(String tenantId, long seq);

    List<ESignature> page(String tenantId, String documentRef, Long beforeSeq, int limit);

    List<ESignature> all(String tenantId);

    /** Current role assignments: latest grant/revoke event per (subject, role) is a grant. */
    List<AccessSubject> currentAssignments(String tenantId);

    void insertAttestation(String tenantId, Attestation a);

    List<Attestation> attestations(String tenantId, Long beforeSeq, int limit);

    Optional<Attestation> attestation(String tenantId, String id);
}
