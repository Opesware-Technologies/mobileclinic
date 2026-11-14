package com.opeshealth.platform.application.records;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Persistence port; every call runs inside the caller's tenant-scoped transaction (RLS binds the tenant). */
public interface ClinicalRecordStore {
    record Page(List<ClinicalRecord> items, String nextCursor) {}
    record Filter(String kind, String patientId, String status) {}

    /** @return false when a record with the same reference already exists (unique reference tables). */
    boolean insert(String table, String tenantId, ClinicalRecord r);
    Optional<ClinicalRecord> find(String table, String tenantId, String id);
    Page page(String table, String tenantId, Filter filter, Set<String> facilityScope, String cursor, int limit);
    /** Writes the mutable fields when the stored version equals {@code expectedVersion}; @return false on a version mismatch. */
    boolean update(String table, String tenantId, ClinicalRecord r, long expectedVersion);
}
