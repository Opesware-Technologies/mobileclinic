package com.opeshealth.patient_access.application.mobile;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port: patient_access.patient_precaution (tenant-bound transaction, forced RLS). */
public interface PrecautionRepository {
    record Precaution(String id, String patientId, String facilityId, String type, String note, Instant startedAt, String startedBy, Instant endedAt, String endedBy, long version) {
        public boolean active() { return endedAt == null; }
    }

    Optional<Precaution> find(String tenantId, String id);
    boolean activeExists(String tenantId, String patientId, String type);
    void insert(String tenantId, Precaution p);
    boolean end(String tenantId, String id, String actor, Instant at, long expectedVersion);
    List<Precaution> forPatient(String tenantId, String patientId, boolean activeOnly);
}
