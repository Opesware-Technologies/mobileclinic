package com.opeshealth.workforce.application;

import com.opeshealth.workforce.domain.PayConfig.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Port for the salary configuration (D830); every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). History tables are insert-only. */
public interface PayConfigRepository {
    /** An employee with the configuration in force on a date (config null when none) and, for a graded config without a base, the scale amount in force on that date. */
    record Row(String employeeId, String employeeNumber, String fullName, String facilityId, Config config, Long scaleBaseXaf) {
        public Long baseXaf() { return config == null ? null : config.c().baseSalaryXaf() != null ? config.c().baseSalaryXaf() : scaleBaseXaf; }
    }
    record EmployeeRef(String id, String employeeNumber, String fullName, String facilityId, boolean offboarded) {}

    // ---- scales
    Optional<Scale> latestScale(String tenantId, String gradeCode);
    Optional<Scale> scaleInForce(String tenantId, String gradeCode, LocalDate on);
    boolean gradeExists(String tenantId, String gradeCode);
    /** Applies an APPROVED scale version (the approval id is stamped on the row). */
    void insertScale(String tenantId, Scale s, String approvalId);
    /** A draft scale for this grade is waiting for a second person. */
    boolean gradePending(String tenantId, String gradeCode);
    /** The scale in force on {@code on} for every grade (newest version per grade), or every version when {@code history}. */
    List<Scale> scales(String tenantId, LocalDate on, boolean history);

    // ---- employee configuration
    Optional<EmployeeRef> employee(String tenantId, String employeeId);
    Optional<EmployeeRef> employeeByNumber(String tenantId, String employeeNumber);
    Optional<Config> latestVersion(String tenantId, String employeeId);
    /** The newest version recorded for exactly this effective date, if any. */
    Optional<Config> latestAtDate(String tenantId, String employeeId, LocalDate effectiveFrom);
    void insertConfig(String tenantId, Config c, String approvalId);
    List<Config> history(String tenantId, String employeeId);
    /** Every non-offboarded employee with the configuration in force on {@code on}, ordered by employee number. */
    List<Row> rows(String tenantId, LocalDate on);
    Optional<Row> row(String tenantId, String employeeId, LocalDate on);

    // ---- maker-checker (D1090)
    void insertChange(String tenantId, PayChange c);
    Optional<PayChange> findChange(String tenantId, String id, boolean forUpdate);
    List<PayChange> changes(String tenantId, String status, int limit);
    boolean decideChange(String tenantId, String id, String status, String checker, Instant at, String note, String appliedRef);
    boolean draftExists(String tenantId, PayChange c);

    // ---- settings and login link
    Optional<Settings> settings(String tenantId);
    void saveSettings(String tenantId, Settings s, boolean insert);
    Optional<String> employeeIdOfSubject(String tenantId, String subjectId);
    Optional<String> subjectOfEmployee(String tenantId, String employeeId);
    void saveLink(String tenantId, String employeeId, String subjectId, Instant at, String by);

    // ---- payslip provenance
    void insertSource(String tenantId, PaySource s);
    Optional<PaySource> source(String tenantId, String payslipId);

    /** Used by payslip generation: the configuration in force on a day, resolved. */
    default Optional<Resolved> resolve(String tenantId, String employeeId, LocalDate on) {
        return row(tenantId, employeeId, on).filter(r -> r.config() != null).map(r -> new Resolved(r.config(), r.baseXaf(), r.config().c().baseSalaryXaf() == null));
    }
}
