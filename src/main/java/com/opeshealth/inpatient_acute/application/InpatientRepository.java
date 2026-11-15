package com.opeshealth.inpatient_acute.application;

import com.opeshealth.inpatient_acute.domain.Inpatient.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). Saves are optimistic (version) and bump it; false = version mismatch. */
public interface InpatientRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    void insertWard(String tenantId, Ward w);
    Optional<Ward> findWard(String tenantId, String id);
    Page<Ward> wards(String tenantId, Set<String> facilityScope, String cursor, int limit);

    void insertBed(String tenantId, Bed b);
    /** Number of beds of the tenant (plan limit check, D360-D369). */
    long countBeds(String tenantId);
    Optional<Bed> findBed(String tenantId, String id, boolean forUpdate);
    boolean saveBed(String tenantId, Bed before, Bed after);
    Page<Bed> beds(String tenantId, String wardId, BedStatus status, Set<String> facilityScope, String cursor, int limit);

    void insertAdmission(String tenantId, Admission a);
    /** Migration: writes the admission exactly as given (status, discharge fields) at version 1. */
    void importAdmission(String tenantId, Admission a);
    boolean bedLabelExists(String tenantId, String wardId, String label);
    Optional<Admission> findAdmission(String tenantId, String id, boolean forUpdate);
    boolean saveAdmission(String tenantId, Admission before, Admission after);
    Page<Admission> admissions(String tenantId, String patientId, AdmissionStatus status, Set<String> facilityScope, String cursor, int limit);

    void insertNote(String tenantId, NursingNote n);
    java.util.Optional<NursingNote> findNote(String tenantId, String id);
    Page<NursingNote> notes(String tenantId, String admissionId, String cursor, int limit);

    void insertFlowsheet(String tenantId, Flowsheet f);
    Optional<Flowsheet> findFlowsheet(String tenantId, String id);
    Page<Flowsheet> flowsheets(String tenantId, String patientId, UnitType unitType, Set<String> facilityScope, String cursor, int limit);
}
