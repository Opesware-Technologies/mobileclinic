package com.opeshealth.workforce.application;

import com.opeshealth.workforce.domain.Shifts.Shift;
import com.opeshealth.workforce.domain.Shifts.ShiftStatus;
import com.opeshealth.workforce.domain.Staff.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). Saves are optimistic (version) and bump it; false = mismatch. */
public interface WorkforceRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    /** Atomically returns the current value and increments it; initialises at {@code start}. */
    long nextSequence(String tenantId, String name, String scope, long start);

    /** Raises the counter so the next generated number is at least {@code nextValue} (never lowers it); migration only. */
    void ensureSequenceAtLeast(String tenantId, String name, String scope, long nextValue);
    boolean employeeNumberTaken(String tenantId, String number);
    boolean payslipNumberTaken(String tenantId, String number);

    void insertEmployee(String tenantId, Employee e);
    Optional<Employee> findEmployee(String tenantId, String id, boolean forUpdate);
    boolean saveEmployee(String tenantId, Employee before, Employee after);
    Page<Employee> employees(String tenantId, Lifecycle status, Department department, String q, Set<String> facilityScope, String cursor, int limit);

    void insertPayslip(String tenantId, Payslip p);
    boolean payslipExists(String tenantId, String employeeId, String periodMonth);
    Optional<Payslip> findPayslip(String tenantId, String id, boolean forUpdate);
    boolean savePayslip(String tenantId, Payslip before, Payslip after);
    /** Writes recomputed amounts and adjustment totals of a DRAFT payslip (the database re-checks consistency); false = version mismatch or no longer draft. */
    boolean savePayslipAmounts(String tenantId, Payslip before, Payslip after);
    Page<Payslip> payslips(String tenantId, String employeeId, String periodMonth, PayslipStatus status, String cursor, int limit);

    // ---- payroll runs and adjustments (V60420) ----
    void insertRun(String tenantId, com.opeshealth.workforce.domain.PayrollRuns.Run r);
    Optional<com.opeshealth.workforce.domain.PayrollRuns.Run> findRun(String tenantId, String id, boolean forUpdate);
    boolean saveRun(String tenantId, com.opeshealth.workforce.domain.PayrollRuns.Run before, com.opeshealth.workforce.domain.PayrollRuns.Run after);
    boolean runExists(String tenantId, String facilityId, String periodMonth);
    Page<com.opeshealth.workforce.domain.PayrollRuns.Run> runs(String tenantId, String periodMonth, PayslipStatus status, Set<String> facilityScope, String cursor, int limit);
    /** Puts every unassigned DRAFT payslip of the period (employees of the facility, or all when facilityId is null) into the run; returns how many joined. */
    int attachDraftPayslips(String tenantId, String runId, String periodMonth, String facilityId);
    /** Puts one new draft payslip into the open DRAFT run of its period (facility run first, else a tenant-wide run); no-op when there is none. */
    void attachToOpenRun(String tenantId, String payslipId, String periodMonth, String employeeFacilityId);
    List<Payslip> runPayslips(String tenantId, String runId, boolean forUpdate);
    com.opeshealth.workforce.domain.PayrollRuns.Totals runTotals(String tenantId, String runId);

    void insertAdjustment(String tenantId, com.opeshealth.workforce.domain.PayrollRuns.Adjustment a);
    Optional<com.opeshealth.workforce.domain.PayrollRuns.Adjustment> findAdjustment(String tenantId, String id);
    boolean removeAdjustment(String tenantId, String id, String actor, Instant at, String reason);
    List<com.opeshealth.workforce.domain.PayrollRuns.Adjustment> adjustments(String tenantId, String payslipId);

    void insertShift(String tenantId, Shift s);
    Optional<Shift> findShift(String tenantId, String id, boolean forUpdate);
    /** Status is the only column a shift may change; false = version mismatch. */
    boolean saveShift(String tenantId, Shift before, Shift after);
    /** Whether the person already holds a non-absent shift overlapping [start, end). */
    boolean overlappingShiftExists(String tenantId, String userId, Instant start, Instant end);
    Page<Shift> shifts(String tenantId, String userId, ShiftStatus status, Instant from, Instant to, Set<String> facilityScope, String cursor, int limit);
}
