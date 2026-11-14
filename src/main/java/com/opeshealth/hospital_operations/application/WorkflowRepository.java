package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.domain.Workflow.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). */
public interface WorkflowRepository {
    record Page<T>(List<T> items, String nextCursor) {}
    record Offset(Instant at, String eventId) {}

    /** Inserts the item unless one with the same dedupe key exists (never reopens or changes an existing one); true = inserted. */
    boolean insertIfAbsent(String tenantId, WorkItem item);
    Optional<WorkItem> find(String tenantId, String id, boolean forUpdate);
    Optional<WorkItem> findByDedupe(String tenantId, String dedupeKey, boolean forUpdate);
    boolean save(String tenantId, WorkItem before, WorkItem after);
    /** Completes the open item with this dedupe key (no-op when missing or not open); creates it already DONE when absent so a late creation event cannot reopen it. Returns true if a row changed. */
    boolean closeByDedupe(String tenantId, String dedupeKey, Status to, Instant at, String actor, WorkItem placeholderIfAbsent);
    /** Closes every open item of the queue for the patient (e.g. the triage item once the nurse has recorded the vitals). */
    int closeOpenForPatient(String tenantId, Queue queue, String patientId, Instant at, String actor);
    Page<WorkItem> list(String tenantId, Queue queue, Status status, String patientId, Set<String> facilityScope, String cursor, int limit);

    boolean markProcessed(String tenantId, String consumer, String eventId);
    Optional<Offset> offset(String tenantId, String consumer);
    void saveOffset(String tenantId, String consumer, Instant at, String eventId);

    void upsertStay(String tenantId, Stay s);
    void dischargeStay(String tenantId, String admissionId, LocalDate dischargeDate);
    /** Stays that have at least one night due on {@code today} (see {@code Workflow.nightsDue}); bounded, oldest first. */
    List<Stay> staysWithNightsDue(String tenantId, LocalDate today, int limit);
    Optional<Stay> findStay(String tenantId, String admissionId, boolean forUpdate);
    /** Records the night as charged and moves {@code next_night}; false = that night was already charged. */
    boolean recordBedDay(String tenantId, String admissionId, LocalDate night, Instant at);
    void advanceNextNight(String tenantId, String admissionId, LocalDate nextNight);

    void insertAdministration(String tenantId, String id, String facilityId, String patientId, String kind, String itemRef, String description, int quantity, String actor, Instant at);
}
