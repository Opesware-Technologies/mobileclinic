package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.outpatient_clinical.application.OutpatientRepository.Page;
import com.opeshealth.outpatient_clinical.domain.RemoteConsult;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/** Port for remote consultations; every method runs inside the service's tenant-scoped transaction. */
public interface ConsultRepository {
    void insert(String tenantId, RemoteConsult c, String createdBy);
    Optional<RemoteConsult> find(String tenantId, String id);
    Page<RemoteConsult> list(String tenantId, RemoteConsult.Status status, String patientId, Set<String> facilityScope, String cursor, int limit);
    /** Sets status; notes and duration only when non-null (as TypeScript {@code !== undefined}); stamps completedAt to {@code at} when status is COMPLETED. */
    void updateStatus(String tenantId, String id, RemoteConsult.Status status, String notes, Integer durationMinutes, Instant at);
}
