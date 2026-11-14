package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.outpatient_clinical.domain.Encounter;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.outpatient_clinical.domain.Preconsult;
import com.opeshealth.outpatient_clinical.domain.TriageVitals;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). */
public interface OutpatientRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    record QueueEntry(Preconsult preconsult, Optional<TriageVitals> latestVitals) {}

    void insertPreconsult(String tenantId, Preconsult p);
    void insertVitals(String tenantId, String facilityId, TriageVitals v);
    Optional<Preconsult> findPreconsult(String tenantId, String id);
    Optional<TriageVitals> findVitals(String tenantId, String id);
    Page<QueueEntry> waitingQueue(String tenantId, String text, Set<String> facilityScope, String cursor, int limit);
    /** Marks every WAITING visit of the patient as completed by this encounter; returns how many. */
    int closeWaitingPreconsults(String tenantId, String patientId, String encounterId);

    void insertEncounter(String tenantId, Encounter e);
    Optional<Encounter> findEncounter(String tenantId, String id);
    Page<Encounter> encountersOfPatient(String tenantId, String patientId, Set<String> facilityScope, String cursor, int limit);

    void insertFollowUp(String tenantId, FollowUp f, String createdBy);
    Optional<FollowUp> findFollowUp(String tenantId, String id);
    Page<FollowUp> followUps(String tenantId, FollowUp.Status status, Set<String> facilityScope, String cursor, int limit);
    /** Sets status and last_contacted_at (always, as in TypeScript) and appends the note, if any. */
    void updateFollowUpStatus(String tenantId, String id, FollowUp.Status status, Instant at, String note, String actor);
}
