package com.opeshealth.outpatient_clinical.application.handover;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port: outpatient_clinical.shift_handover and outpatient_clinical.progress_note (tenant-bound transaction, forced RLS). */
public interface MobileNotesRepository {
    record Handover(String id, String facilityId, String patientId, String patientName, String clinicNumber, String situation, String background, String assessment,
                    String recommendation, String writtenBy, Instant writtenAt, String acknowledgedBy, Instant acknowledgedAt, long version) {
        public boolean acknowledged() { return acknowledgedAt != null; }
    }

    record ProgressNote(String id, String facilityId, String patientId, String patientName, String clinicNumber, String template, String subjective, String objective,
                        String assessment, String plan, String status, String author, Instant createdAt, Instant signedAt, long version) {}

    /** Keyset position: the last row of the previous page (written_at desc, id desc). */
    record Cursor(Instant at, String id) {}

    Optional<Handover> findHandover(String tenantId, String id);
    void insertHandover(String tenantId, Handover h);
    boolean acknowledgeHandover(String tenantId, String id, String actor, Instant at, long expectedVersion);
    /** Newest first; facilityIds null = every facility (the caller's scope is applied by the service); open = unacknowledged only, null = both. */
    List<Handover> listHandovers(String tenantId, java.util.Set<String> facilityIds, Boolean open, Cursor after, int limit);

    Optional<ProgressNote> findNote(String tenantId, String id);
    void insertNote(String tenantId, ProgressNote n);
    boolean signNote(String tenantId, String id, Instant at, long expectedVersion);
    /** Replaces the sections of a DRAFT note (server autosave / continue on another device); version + 1. */
    boolean updateDraftNote(String tenantId, String id, String template, String subjective, String objective, String assessment, String plan, long expectedVersion);
    List<ProgressNote> notesForPatient(String tenantId, String patientId, int limit);
}
