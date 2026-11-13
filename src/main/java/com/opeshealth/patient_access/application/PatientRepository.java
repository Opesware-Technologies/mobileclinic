package com.opeshealth.patient_access.application;

import com.opeshealth.patient_access.domain.Patient;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port. All methods run inside a tenant-scoped transaction opened by the service (RLS binds the tenant). */
public interface PatientRepository {

    /** Atomically returns the current value and increments it; initialises the counter at {@code start}. */
    long nextCounter(String tenantId, String facilityId, String counterName, long start);

    void insert(String tenantId, Patient p, String createdBy);

    Optional<Patient> find(String tenantId, String id, boolean includeArchived);

    /** @return false when the version did not match (optimistic lock). */
    boolean update(String tenantId, Patient p, long expectedVersion);

    boolean archive(String tenantId, String id, String actor, String reason, Instant at);

    /** Newest registered first; {@code cursor} is the opaque value returned by the previous page. */
    Page list(String tenantId, Query q, String cursor, int limit);

    record Query(String text, AgeBracket bracket, boolean includeArchived, java.util.Set<String> facilityScope) {}

    record Page(List<Patient> items, String nextCursor) {}

    /** Age brackets exactly as offlineSqlEngine.getPatientsByAgeBracket (E:1371): <15, 15-64, >=65. */
    enum AgeBracket { ALL, PEDIATRIC, ADULT, GERIATRIC }
}
