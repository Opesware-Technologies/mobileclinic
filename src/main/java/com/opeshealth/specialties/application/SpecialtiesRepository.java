package com.opeshealth.specialties.application;

import com.opeshealth.specialties.domain.Programs.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). */
public interface SpecialtiesRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    void insertPregnancy(String tenantId, Pregnancy p);
    Optional<Pregnancy> findPregnancy(String tenantId, String id);
    Page<Pregnancy> pregnancies(String tenantId, String patientId, PregnancyStatus status, Set<String> facilityScope, String cursor, int limit);

    void insertHiv(String tenantId, Hiv h);
    Optional<Hiv> findHiv(String tenantId, String id);
    Page<Hiv> hivRecords(String tenantId, String patientId, HivStatus status, Set<String> facilityScope, String cursor, int limit);
}
