package com.opeshealth.outpatient_clinical.application.draft;

import java.time.Instant;
import java.util.Optional;

/** Port: outpatient_clinical.clinical_draft (tenant-bound transaction, forced RLS, no DELETE). */
public interface ClinicalDraftRepository {
    record Draft(String kind, String id, String facilityId, String patientId, String ownerActor, String step, String formJson, String status, String leaseLinkId,
                 String leaseDevice, String leaseLabel, Instant leaseExpiresAt, Instant createdAt, Instant updatedAt, long version) {}

    Optional<Draft> find(String tenantId, String kind, String id);
    void insert(String tenantId, Draft d);
    /** Step, form, status, updated_at and version (d.version() is the NEW version). */
    boolean updateContent(String tenantId, Draft d, long expectedVersion);
    /** The editing lease only; never changes the content version. */
    void setLease(String tenantId, String kind, String id, String linkId, String device, String label, Instant expiresAt);
    boolean recordedEncounterExists(String tenantId, String id);
}
