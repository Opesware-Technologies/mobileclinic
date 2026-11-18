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

    /** Migration: raises the counter so the next generated number is at least {@code nextAtLeast} (never lowers it); {@code start} is the configured first number. */
    void raiseSequence(String tenantId, String facilityId, String name, int year, long start, long nextAtLeast);
    /** Migration: writes the order exactly as given (status, timestamps, results, notes) at version 1. */
    void importLab(String tenantId, LabOrder o);
    Optional<LabOrder> findLabByAccession(String tenantId, String facilityId, String accessionNumber);
    /** Migration: writes the study exactly as given at version 1. */
    void importStudy(String tenantId, RadiologyStudy s);
    Optional<RadiologyStudy> findStudyByNumber(String tenantId, String facilityId, String studyNumber);

    /** Bumps the order version after a signed result version was appended (D1053), so an If-Match holder notices the change; false = version mismatch. */
    boolean touchLab(String tenantId, String id, long expectedVersion);
    boolean isLegacyAccession(String tenantId, String id);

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
