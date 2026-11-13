package com.opeshealth.diagnostics.application;

import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.diagnostics.domain.RadiologyStudy;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). */
public interface DiagnosticsRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    /** Atomically returns the current value and increments it; initialises at {@code start}. */
    long nextSequence(String tenantId, String facilityId, String name, int year, long start);

    void insertLab(String tenantId, LabOrder o);
    Optional<LabOrder> findLab(String tenantId, String id, boolean forUpdate);
    /** Persists the mutable columns, appends new results/notes and bumps the version; false = version mismatch. */
    boolean saveLab(String tenantId, LabOrder before, LabOrder after);
    Page<LabOrder> labs(String tenantId, String patientId, LabOrder.Status status, LabOrder.Urgency urgency, Set<String> facilityScope, String cursor, int limit);

    void insertStudy(String tenantId, RadiologyStudy s);
    Optional<RadiologyStudy> findStudy(String tenantId, String id, boolean forUpdate);
    boolean saveStudy(String tenantId, RadiologyStudy before, RadiologyStudy after);
    Page<RadiologyStudy> studies(String tenantId, String patientId, RadiologyStudy.Status status, Set<String> facilityScope, String cursor, int limit);
}
