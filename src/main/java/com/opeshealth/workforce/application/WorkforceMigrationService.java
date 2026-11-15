package com.opeshealth.workforce.application;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.CameroonPayroll;
import com.opeshealth.workforce.domain.Staff.*;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.opeshealth.platform.application.migration.Reconciliation.blank;
import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports legacy staff records and payslips ({@code state.staffEmployees}, {@code state.payrollSlips}). Admin only (personnel data); idempotent (existing ids
 * skipped); reconciled through {@link Reconciliation}. Legacy ids and employee numbers are kept and the EMP-YYYY-NNN / PAIE-CM-YYYY-MM-NNN counters are raised
 * past the imported numbers. The legacy staff record has no facility and no CNPS matricule (the TypeScript fabricated one on every payslip): the facility is the
 * request facility and the matricule stays empty. Licence number, phone and email are required by the typed model, so a record without them is rejected, not filled.
 *
 * <p>Payslips (CLINICAL-RISK: statutory payroll): the figures are never trusted. Each slip is RECOMPUTED with the ported {@link CameroonPayroll} rule from its base
 * salary and allowances and every one of the 13 legacy result figures must be equal; any mismatch, fractional amount, wrong employee number or duplicate
 * employee/month rejects the slip with the reason. Only DRAFT slips are imported: the legacy record carries no approver and no payment date, and the typed model
 * requires them (separation of duties, a real payment timestamp), so an approved or paid slip is REJECTED rather than given an invented approver or date, and a draft
 * with the DIPE declaration flag is rejected as inconsistent. The owner decides how closed periods are loaded (docs/CLINICAL_REVIEW_TODO.md).
 */
public class WorkforceMigrationService {
    public static final String MODULE = "workforce";
    public static final String LEGACY_ACTOR = "legacy-import";
    private static final Pattern EMP = Pattern.compile("^EMP-(\\d{4})-(\\d+)$"), PAIE = Pattern.compile("^PAIE-CM-(\\d{4}-\\d{2})-(\\d+)$");

    public record LegacyEmployee(String id, String employeeNumber, String fullName, String role, String systemAppRole, String department, String contractType, String onmcLicenseNumber, String licenseExpiryDate,
                                 String hireDate, String phone, String email, String status, String emergencyContact, Double lastAppraisalScore, Double annualLeaveDaysRemaining, String assignedWard) {}
    public record LegacyPayslip(String id, String payslipNumber, String employeeId, String employeeNumber, String periodMonth, Double baseSalaryXaf, Double onCallAllowanceXaf, Double clinicalRiskAllowanceXaf,
                                Double transportHousingAllowanceXaf, Double grossSalaryXaf, Double cnpsPvidEmployeeXaf, Double irppTaxXaf, Double cacSurtaxXaf, Double creditFoncierEmployeeXaf, Double ravTaxXaf,
                                Double tdlTaxXaf, Double totalEmployeeDeductionsXaf, Double cnpsFamilyAllowanceEmployerXaf, Double cnpsPvidEmployerXaf, Double cnpsWorkInjuryEmployerXaf,
                                Double totalEmployerCnpsXaf, Double netPayableXaf, String paymentMethod, Boolean dipeDeclared, String status, String generatedAt) {}
    public record LegacyExport(List<LegacyEmployee> staffEmployees, List<LegacyPayslip> payrollSlips) {}

    private final TenantScopedTransactions tx;
    private final WorkforceRepository repo;
    private final WorkforceEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    private PayrollParameters payrollParameters = PayrollParameters.NOT_CONFIGURED;
    public WorkforceMigrationService withPayrollParameters(PayrollParameters p) { this.payrollParameters = java.util.Objects.requireNonNull(p); return this; }

    public WorkforceMigrationService(TenantScopedTransactions tx, WorkforceRepository repo, WorkforceEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new WorkforceException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new WorkforceException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new WorkforceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyEmployee> emps = nz(export == null ? null : export.staffEmployees());
        List<LegacyPayslip> slips = nz(export == null ? null : export.payrollSlips());
        try {
            Reconciliation.checkSizes(emps, slips);
        } catch (IllegalArgumentException e) {
            throw new WorkforceException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Map<String, Employee> accepted = new HashMap<>();
            Map<String, long[]> maxNumber = new HashMap<>();   // "EMP|2026" or "PAIE|2026-03" -> {max}

            EntityRun ee = new EntityRun("staffEmployees", emps.size());
            Set<String> numbers = new HashSet<>();
            for (LegacyEmployee le : emps) {
                String id = le == null ? null : le.id();
                try {
                    Employee e = toEmployee(facilityId, le, now);
                    Optional<Employee> existing = accepted.containsKey(e.id()) ? Optional.of(accepted.get(e.id())) : repo.findEmployee(ctx.tenantId(), e.id(), false);
                    if (existing.isPresent()) {
                        accepted.putIfAbsent(e.id(), existing.get());
                        ee.skip(identity(e), identity(existing.get()));
                        continue;
                    }
                    if (!numbers.add(e.employeeNumber()) || repo.employeeNumberTaken(ctx.tenantId(), e.employeeNumber())) { ee.reject(id, "employee number already used: " + e.employeeNumber()); continue; }
                    accepted.put(e.id(), e);
                    track(maxNumber, "EMP|", EMP, e.employeeNumber());
                    if (dryRun) { ee.imported(line(e), line(e)); continue; }
                    repo.insertEmployee(ctx.tenantId(), e);
                    ee.imported(line(e), line(repo.findEmployee(ctx.tenantId(), e.id(), false).orElseThrow()));
                } catch (RuntimeException e) {
                    ee.reject(id, e.getMessage());
                }
            }

            EntityRun pe = new EntityRun("payrollSlips", slips.size());
            Set<String> slipNumbers = new HashSet<>(), periods = new HashSet<>(), acceptedSlips = new HashSet<>();
            for (LegacyPayslip ls : slips) {
                String id = ls == null ? null : ls.id();
                try {
                    Payslip p = toPayslip(ctx, ls, accepted, now);
                    Optional<Payslip> existing = acceptedSlips.contains(p.id()) ? Optional.of(p) : repo.findPayslip(ctx.tenantId(), p.id(), false);
                    if (existing.isPresent()) {
                        acceptedSlips.add(p.id());
                        pe.skip(identity(p), identity(existing.get()));
                        continue;
                    }
                    if (!slipNumbers.add(p.payslipNumber()) || repo.payslipNumberTaken(ctx.tenantId(), p.payslipNumber())) { pe.reject(id, "payslip number already used: " + p.payslipNumber()); continue; }
                    if (!periods.add(p.employeeId() + "|" + p.periodMonth()) || repo.payslipExists(ctx.tenantId(), p.employeeId(), p.periodMonth())) {
                        slipNumbers.remove(p.payslipNumber());
                        pe.reject(id, "a payslip already exists for this employee and month");
                        continue;
                    }
                    acceptedSlips.add(p.id());
                    track(maxNumber, "PAIE|", PAIE, p.payslipNumber());
                    if (dryRun) { pe.imported(line(p), line(p)); continue; }
                    repo.insertPayslip(ctx.tenantId(), p);
                    pe.imported(line(p), line(repo.findPayslip(ctx.tenantId(), p.id(), false).orElseThrow()));
                } catch (RuntimeException e) {
                    pe.reject(id, e.getMessage());
                }
            }

            if (!dryRun) {
                for (var e : maxNumber.entrySet()) {
                    String[] k = e.getKey().split("\\|");
                    repo.ensureSequenceAtLeast(ctx.tenantId(), k[0].equals("EMP") ? "employee" : "payslip", k[1], e.getValue()[0] + 1);
                }
            }
            var all = List.of(ee.finish(), pe.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "workforce.migration.completed",
                        "{\"runId\":\"" + runId + "\",\"employees\":" + all.get(0).imported() + ",\"payslips\":" + all.get(1).imported() + "}");
            }
            return report;
        });
    }

    private static void track(Map<String, long[]> max, String prefix, Pattern p, String number) {
        Matcher m = p.matcher(number);
        if (!m.matches()) return;
        long v;
        try {
            v = Long.parseLong(m.group(2));
        } catch (NumberFormatException e) {
            return;
        }
        long[] cell = max.computeIfAbsent(prefix + m.group(1), k -> new long[] {0});
        cell[0] = Math.max(cell[0], v);
    }

    private Employee toEmployee(String facility, LegacyEmployee le, Instant now) {
        if (le == null) throw new IllegalArgumentException("empty record");
        validId(le.id());
        required(le.employeeNumber(), "employeeNumber"); len(le.employeeNumber(), 40, "employeeNumber");
        required(le.fullName(), "fullName"); len(le.fullName(), 200, "fullName");
        required(le.role(), "role"); required(le.systemAppRole(), "systemAppRole"); required(le.department(), "department"); required(le.contractType(), "contractType");
        required(le.onmcLicenseNumber(), "onmcLicenseNumber"); required(le.hireDate(), "hireDate"); required(le.phone(), "phone"); required(le.email(), "email"); required(le.status(), "status");
        len(le.onmcLicenseNumber(), 100, "onmcLicenseNumber"); len(le.phone(), 60, "phone"); len(le.email(), 200, "email"); len(le.emergencyContact(), 300, "emergencyContact"); len(le.assignedWard(), 120, "assignedWard");
        Integer score = le.lastAppraisalScore() == null ? null : (int) whole(le.lastAppraisalScore(), "lastAppraisalScore");
        try {
            return new Employee(le.id(), facility, le.employeeNumber().trim(), le.fullName().trim(), Role.fromDb(le.role()), SystemRole.fromDb(le.systemAppRole()), Department.fromDb(le.department()),
                    Contract.fromDb(le.contractType()), le.onmcLicenseNumber().trim(), blank(le.licenseExpiryDate()) == null ? null : date(le.licenseExpiryDate(), "licenseExpiryDate"), date(le.hireDate(), "hireDate"),
                    le.phone().trim(), le.email().trim(), Lifecycle.fromDb(le.status()), blank(le.emergencyContact()), score, (int) whole(le.annualLeaveDaysRemaining(), "annualLeaveDaysRemaining"),
                    blank(le.assignedWard()), null, LEGACY_ACTOR, now, 1);
        } catch (StaffValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private Payslip toPayslip(TenantContext ctx, LegacyPayslip ls, Map<String, Employee> accepted, Instant now) {
        if (ls == null) throw new IllegalArgumentException("empty record");
        validId(ls.id());
        required(ls.payslipNumber(), "payslipNumber"); len(ls.payslipNumber(), 40, "payslipNumber");
        required(ls.employeeId(), "employeeId"); required(ls.status(), "status"); required(ls.paymentMethod(), "paymentMethod"); len(ls.paymentMethod(), 100, "paymentMethod");
        Employee e = accepted.get(ls.employeeId());
        if (e == null) e = repo.findEmployee(ctx.tenantId(), ls.employeeId(), false).orElseThrow(() -> new IllegalArgumentException("unknown employee " + ls.employeeId()));
        if (ls.employeeNumber() != null && !ls.employeeNumber().equals(e.employeeNumber())) throw new IllegalArgumentException("employeeNumber " + ls.employeeNumber() + " does not match the employee (" + e.employeeNumber() + ")");
        PayslipStatus status = PayslipStatus.fromDb(ls.status());
        if (status != PayslipStatus.DRAFT) throw new IllegalArgumentException("a " + status.db() + " payslip cannot be imported: the legacy record has no approver or payment date (only drafts are imported)");
        if (Boolean.TRUE.equals(ls.dipeDeclared())) throw new IllegalArgumentException("a draft payslip cannot carry a DIPE declaration");
        if (e.status() == Lifecycle.OFFBOARDED) throw new IllegalArgumentException("an offboarded employee cannot be paid");
        long base = whole(ls.baseSalaryXaf(), "baseSalaryXaf"), onCall = whole(ls.onCallAllowanceXaf(), "onCallAllowanceXaf"), risk = whole(ls.clinicalRiskAllowanceXaf(), "clinicalRiskAllowanceXaf"),
                transport = whole(ls.transportHousingAllowanceXaf(), "transportHousingAllowanceXaf");
        if (ls.periodMonth() == null || !ls.periodMonth().matches("^[0-9]{4}-(0[1-9]|1[0-2])$")) throw new IllegalArgumentException("periodMonth must be yyyy-MM");
        CameroonPayroll.Result r = CameroonPayroll.calculate(payrollParameters.effectiveFor(java.time.YearMonth.parse(ls.periodMonth())), base, onCall, risk, transport);
        mismatch("grossSalaryXaf", ls.grossSalaryXaf(), r.grossSalaryXaf());
        mismatch("cnpsPvidEmployeeXaf", ls.cnpsPvidEmployeeXaf(), r.cnpsPvidEmployeeXaf());
        mismatch("irppTaxXaf", ls.irppTaxXaf(), r.irppTaxXaf());
        mismatch("cacSurtaxXaf", ls.cacSurtaxXaf(), r.cacSurtaxXaf());
        mismatch("creditFoncierEmployeeXaf", ls.creditFoncierEmployeeXaf(), r.creditFoncierEmployeeXaf());
        mismatch("ravTaxXaf", ls.ravTaxXaf(), r.ravTaxXaf());
        mismatch("tdlTaxXaf", ls.tdlTaxXaf(), r.tdlTaxXaf());
        mismatch("totalEmployeeDeductionsXaf", ls.totalEmployeeDeductionsXaf(), r.totalEmployeeDeductionsXaf());
        mismatch("cnpsFamilyAllowanceEmployerXaf", ls.cnpsFamilyAllowanceEmployerXaf(), r.cnpsFamilyAllowanceEmployerXaf());
        mismatch("cnpsPvidEmployerXaf", ls.cnpsPvidEmployerXaf(), r.cnpsPvidEmployerXaf());
        mismatch("cnpsWorkInjuryEmployerXaf", ls.cnpsWorkInjuryEmployerXaf(), r.cnpsWorkInjuryEmployerXaf());
        mismatch("totalEmployerCnpsXaf", ls.totalEmployerCnpsXaf(), r.totalEmployerCnpsXaf());
        mismatch("netPayableXaf", ls.netPayableXaf(), r.netPayableXaf());
        if (ls.periodMonth() == null || !ls.periodMonth().matches("^[0-9]{4}-(0[1-9]|1[0-2])$")) throw new IllegalArgumentException("periodMonth must be yyyy-MM");
        Instant generated = ls.generatedAt() == null || ls.generatedAt().isBlank() ? now
                : ls.generatedAt().length() == 10 ? LocalDate.parse(ls.generatedAt()).atStartOfDay().toInstant(ZoneOffset.UTC) : Instant.parse(ls.generatedAt()).truncatedTo(ChronoUnit.MICROS);
        try {
            return new Payslip(ls.id(), ls.payslipNumber().trim(), e.id(), e.employeeNumber(), e.fullName(), e.role().db(), e.department().db(), e.contract().db(), e.cnpsMatricule(), ls.periodMonth(), base, onCall, risk, transport, r,
                    ls.paymentMethod().trim(), false, PayslipStatus.DRAFT, LEGACY_ACTOR, null, null, generated, 1);
        } catch (StaffValidationException ex) {
            throw new IllegalArgumentException(ex.getMessage());
        }
    }

    /** The legacy figure must be present and exactly equal to the recomputed statutory figure. */
    private static void mismatch(String field, Double legacy, double computed) {
        if (legacy == null) throw new IllegalArgumentException(field + " is required");
        if (legacy != computed) throw new IllegalArgumentException(field + " " + trim(legacy) + " does not match the statutory recomputation " + trim(computed));
    }

    private static String trim(double d) { return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d); }

    private static long whole(Double d, String field) {
        if (d == null) throw new IllegalArgumentException(field + " is required");
        if (d.isNaN() || d.isInfinite() || d != Math.rint(d)) throw new IllegalArgumentException(field + " must be a whole number (no fractions are rounded)");
        if (d < 0) throw new IllegalArgumentException(field + " cannot be negative");
        if (d > 9.0e15) throw new IllegalArgumentException(field + " is too large");
        return d.longValue();
    }

    private static LocalDate date(String s, String field) {
        try {
            return LocalDate.parse(s.substring(0, Math.min(10, s.length())));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    // ---- canonical lines ----------------------------------------------------------------------------------------------------
    static String line(Employee e) {
        return String.join("|", "EMP", e.id(), e.employeeNumber(), e.fullName(), e.role().db(), e.systemRole().db(), e.department().db(), e.contract().db(), e.onmcLicenseNumber(), n(e.licenseExpiryDate()), e.hireDate().toString(),
                e.phone(), e.email(), e.status().db(), n(e.emergencyContact()), n(e.lastAppraisalScore()), String.valueOf(e.annualLeaveDaysRemaining()), n(e.assignedWard()));
    }

    /** Skipped employees compare identity only: details and lifecycle legitimately change through the API after the import. */
    static String identity(Employee e) { return String.join("|", "EMP-ID", e.id(), e.employeeNumber(), e.fullName()); }

    static String line(Payslip p) {
        var c = p.calc();
        return String.join("|", "PAY", p.id(), p.payslipNumber(), p.employeeId(), p.periodMonth(), String.valueOf(p.baseSalaryXaf()), String.valueOf(p.onCallAllowanceXaf()), String.valueOf(p.clinicalRiskAllowanceXaf()),
                String.valueOf(p.transportHousingAllowanceXaf()), String.valueOf((long) c.grossSalaryXaf()), String.valueOf((long) c.totalEmployeeDeductionsXaf()), String.valueOf((long) c.totalEmployerCnpsXaf()),
                String.valueOf((long) c.netPayableXaf()), p.paymentMethod(), p.status().db(), String.valueOf(p.generatedAt().toEpochMilli()));
    }

    static String identity(Payslip p) { return String.join("|", "PAY-ID", p.id(), p.payslipNumber(), p.employeeId(), p.periodMonth(), String.valueOf((long) p.calc().netPayableXaf())); }
}
