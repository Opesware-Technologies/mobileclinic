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

    /** Facility-specific config, else the tenant default (facility ''), else empty. */
    Optional<Numbering> findNumbering(String tenantId, String facilityId);

    void upsertNumbering(String tenantId, String facilityId, String prefix, long start, String actor);

    /** True once a number has been issued for this tenant+facility (the start value is then frozen). */
    boolean counterExists(String tenantId, String facilityId, String counterName);

    /** @return false when the version did not match. Throws on a duplicate number (unique index). */
    boolean updateClinicNumber(String tenantId, String id, String newNumber, long expectedVersion);

    void addNumberHistory(String tenantId, Patient before, String newNumber, String reason, String actor);

    record Numbering(String prefix, long start) {}

    Optional<Patient> find(String tenantId, String id, boolean includeArchived);

    boolean isArchived(String tenantId, String id);

    /** Raises the next value of a counter to at least {@code minNext} (never lowers it); creates it when absent. */
    void ensureCounterAtLeast(String tenantId, String facilityId, String counterName, long minNext);

    boolean clinicNumberTaken(String tenantId, String facilityId, String clinicNumber);

    void saveMigrationRun(String tenantId, String runId, String facilityId, String actor, boolean dryRun, String reportJson);

    /** @return false when the version did not match (optimistic lock). */
    boolean update(String tenantId, Patient p, long expectedVersion);

    boolean archive(String tenantId, String id, String actor, String reason, Instant at);

    /** Newest registered first; {@code cursor} is the opaque value returned by the previous page. */
    Page list(String tenantId, Query q, String cursor, int limit);

    /** Counts per age bracket over the same scope as {@link #list} (archived excluded unless asked), exactly as offlineSqlEngine.getAgeBracketStats (E:1379). */
    AgeBracketStats ageBracketStats(String tenantId, java.util.Set<String> facilityScope, boolean includeArchived);

    /** {@code total = pediatric + adult + geriatric}; brackets are <15, 15-64, >=65. */
    record AgeBracketStats(long total, long pediatric, long adult, long geriatric) {}

    record Query(String text, AgeBracket bracket, boolean includeArchived, java.util.Set<String> facilityScope) {}

    record Page(List<Patient> items, String nextCursor) {}

    /** Age brackets exactly as offlineSqlEngine.getPatientsByAgeBracket (E:1371): <15, 15-64, >=65. */
    enum AgeBracket { ALL, PEDIATRIC, ADULT, GERIATRIC }
}
