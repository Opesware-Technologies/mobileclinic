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
    Page<Payslip> payslips(String tenantId, String employeeId, String periodMonth, PayslipStatus status, String cursor, int limit);

    void insertShift(String tenantId, Shift s);
    Optional<Shift> findShift(String tenantId, String id, boolean forUpdate);
    /** Status is the only column a shift may change; false = version mismatch. */
    boolean saveShift(String tenantId, Shift before, Shift after);
    /** Whether the person already holds a non-absent shift overlapping [start, end). */
    boolean overlappingShiftExists(String tenantId, String userId, Instant start, Instant end);
    Page<Shift> shifts(String tenantId, String userId, ShiftStatus status, Instant from, Instant to, Set<String> facilityScope, String cursor, int limit);
}
