package com.opeshealth.workforce.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.application.WorkforceRepository.Page;
import com.opeshealth.workforce.domain.Staff.*;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

/**
 * Staff records and payslips. Personnel and payroll data are sensitive: every operation is admin-only (placeholder, D43; no HR, payroll or accountant role exists yet) and
 * platform staff (saas_admin) are excluded. Employee numbers EMP-YYYY-NNN are tenant-wide from 1; payslip numbers PAIE-CM-YYYY-MM-NNN count per month (TypeScript: list length + 1 across all months).
 */
public class StaffService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public StaffService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    /** Staff records and payslip preparation/reads: clinic admin and the HR login role. */
    public static final Set<String> ROLES = Set.of("admin", "hr_payroll");
    /** Payslip approval, rejection and payment release: admin or the finance checker (accountant). Maker-checker: never the preparer (409 SEPARATION_OF_DUTIES). */
    public static final Set<String> APPROVE_PAY_ROLES = Set.of("admin", "accountant");
    /** Roles that see personal identifiers on a payslip. A reader holding none of these (the accountant) gets the minimum-necessary projection. */
    public static final Set<String> PAYSLIP_PII_ROLES = Set.of("admin", "hr_payroll");
    /** Payslip reads: ROLES plus the read-only accountant (posts payroll to the books; never writes here). */
    public static final Set<String> PAYSLIP_READ_ROLES = Set.of("admin", "hr_payroll", "accountant");

    public record EmployeeInput(String facilityId, String fullName, Role role, SystemRole systemRole, Department department, Contract contract, String onmcLicenseNumber, LocalDate licenseExpiryDate,
                                LocalDate hireDate, String phone, String email, Lifecycle status, String emergencyContact, Integer lastAppraisalScore, int annualLeaveDaysRemaining, String assignedWard, String cnpsMatricule, String staffRoleCode) {
        public EmployeeInput(String facilityId, String fullName, Role role, SystemRole systemRole, Department department, Contract contract, String onmcLicenseNumber, LocalDate licenseExpiryDate,
                             LocalDate hireDate, String phone, String email, Lifecycle status, String emergencyContact, Integer lastAppraisalScore, int annualLeaveDaysRemaining, String assignedWard, String cnpsMatricule) {
            this(facilityId, fullName, role, systemRole, department, contract, onmcLicenseNumber, licenseExpiryDate, hireDate, phone, email, status, emergencyContact, lastAppraisalScore, annualLeaveDaysRemaining, assignedWard, cnpsMatricule, null);
        }
    }
    /** The payslip request: WHO and WHICH month only. Every figure comes from the pay configuration in force (D834). */
    public record PayslipRequestInput(String employeeId, String periodMonth, String paymentMethod) {}
    public record PayslipInput(String employeeId, String periodMonth, long baseSalaryXaf, long onCallAllowanceXaf, long clinicalRiskAllowanceXaf, long transportHousingAllowanceXaf, String paymentMethod) {}

    private final TenantScopedTransactions tx;
    private final WorkforceRepository repo;
    private final WorkforceEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private PayrollParameters payrollParameters = PayrollParameters.NOT_CONFIGURED;
    private PayConfigRepository payConfig;

    /** Source of the clinic's salary configuration (D834); until wired, generating a payslip from configuration fails closed. */
    public StaffService withPayConfig(PayConfigRepository r) { this.payConfig = java.util.Objects.requireNonNull(r); return this; }

    /** Source of the statutory parameters (D800); until wired, generating a payslip fails closed. */
    public StaffService withPayrollParameters(PayrollParameters p) { this.payrollParameters = java.util.Objects.requireNonNull(p); return this; }

    public StaffService(TenantScopedTransactions tx, WorkforceRepository repo, WorkforceEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    // ---- staff ------------------------------------------------------------------------------------------------------------
    public Employee onboard(TenantContext ctx, EmployeeInput in, String key) {
        requireRole(ctx);
        requireFacility(ctx, in.facilityId());
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "employee|" + in);
            if (replay != null) { var replayed = repo.findEmployee(ctx.tenantId(), replay, false).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
            Instant now = now();
            int year = now.atZone(ZoneOffset.UTC).getYear();
            long seq = repo.nextSequence(ctx.tenantId(), "employee", String.valueOf(year), 1);
            Employee e = valid(() -> new Employee(UUID.randomUUID().toString(), in.facilityId(), "EMP-" + year + "-" + String.format("%03d", seq), in.fullName(), in.role(), in.systemRole(), in.department(), in.contract(),
                    in.onmcLicenseNumber(), in.licenseExpiryDate(), in.hireDate(), in.phone(), in.email(), in.status(), blank(in.emergencyContact()), in.lastAppraisalScore(), in.annualLeaveDaysRemaining(),
                    blank(in.assignedWard()), blank(in.cnpsMatricule()), ctx.actorId(), now, 1).withStaffRoleCode(blank(in.staffRoleCode())));
            repo.insertEmployee(ctx.tenantId(), e);
            Employee issued = repo.findEmployee(ctx.tenantId(), e.id(), false).orElseThrow();   // the database issued the staff ID
            events.publish(ctx, e.facilityId(), e.id(), "staff_employee", "workforce.employee.onboarded", "{\"employeeId\":\"" + e.id() + "\",\"number\":\"" + e.employeeNumber() + "\",\"staffId\":\"" + issued.staffId() + "\"}");
            audit.record(ctx, e.facilityId(), "CREATE_STAFF", e.id(), "Onboarded employee " + e.id() + " with staff ID " + issued.staffId());
            remember(ctx, key, "employee|" + in, e.id());
            return issued;
        });
    }

    /** Full replacement of the editable fields (the number and creator never change). */
    public Employee update(TenantContext ctx, String id, EmployeeInput in) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            Employee before = loadEmployee(ctx, id, true);
            Employee replacement = valid(() -> new Employee(id, before.facilityId(), before.employeeNumber(), in.fullName(), in.role(), in.systemRole(), in.department(), in.contract(), in.onmcLicenseNumber(),
                    in.licenseExpiryDate(), in.hireDate(), in.phone(), in.email(), in.status(), blank(in.emergencyContact()), in.lastAppraisalScore(), in.annualLeaveDaysRemaining(), blank(in.assignedWard()), blank(in.cnpsMatricule()),
                    before.createdByActor(), before.createdAt(), before.version()).withStaffRoleCode(blank(in.staffRoleCode())));
            Employee after = valid(() -> before.withChanges(replacement));
            if (!repo.saveEmployee(ctx.tenantId(), before, after)) throw new WorkforceException(Kind.VERSION_CONFLICT, "employee changed concurrently");
            events.publish(ctx, before.facilityId(), id, "staff_employee", "workforce.employee.updated", "{\"employeeId\":\"" + id + "\"}");
            audit.record(ctx, before.facilityId(), "UPDATE_STAFF", id, "Updated staff record " + id);
            return repo.findEmployee(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    /** Replaces the hard delete of TypeScript: the record is kept and marked offboarded. */
    public Employee offboard(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            Employee before = loadEmployee(ctx, id, true);
            Employee after = valid(before::offboarded);
            if (!repo.saveEmployee(ctx.tenantId(), before, after)) throw new WorkforceException(Kind.VERSION_CONFLICT, "employee changed concurrently");
            events.publish(ctx, before.facilityId(), id, "staff_employee", "workforce.employee.offboarded", "{\"employeeId\":\"" + id + "\"}");
            audit.record(ctx, before.facilityId(), "DELETE_STAFF", id, "Archived staff member " + id);
            return repo.findEmployee(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Employee get(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> loadEmployee(ctx, id, false));
    }

    public Page<Employee> list(TenantContext ctx, Lifecycle status, Department department, String q, String cursor, int limit) {
        requireRole(ctx);
        return tx.execute(ctx, () -> repo.employees(ctx.tenantId(), status, department, q == null || q.isBlank() ? null : q.trim(), ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    // ---- payslips ---------------------------------------------------------------------------------------------------------
    public Payslip generate(TenantContext ctx, PayslipInput in, String key) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "payslip|" + in);
            if (replay != null) return repo.findPayslip(ctx.tenantId(), replay, false).orElseThrow();
            if (in.periodMonth() == null || !in.periodMonth().matches("^[0-9]{4}-(0[1-9]|1[0-2])$")) throw new WorkforceException(Kind.INVALID, "periodMonth must be yyyy-MM");
            Employee e = loadEmployee(ctx, in.employeeId(), false);
            if (repo.payslipExists(ctx.tenantId(), e.id(), in.periodMonth())) throw new WorkforceException(Kind.INVALID, "a payslip already exists for this employee and month");
            long seq = repo.nextSequence(ctx.tenantId(), "payslip", String.valueOf(in.periodMonth()), 1);
            Payslip p = valid(() -> Payslip.draft(payrollParameters.effectiveFor(java.time.YearMonth.parse(in.periodMonth())), UUID.randomUUID().toString(), "PAIE-CM-" + in.periodMonth() + "-" + String.format("%03d", seq), e, in.periodMonth(), in.baseSalaryXaf(), in.onCallAllowanceXaf(),
                    in.clinicalRiskAllowanceXaf(), in.transportHousingAllowanceXaf(), in.paymentMethod(), ctx.actorId(), now()));
            repo.insertPayslip(ctx.tenantId(), p);
            repo.attachToOpenRun(ctx.tenantId(), p.id(), p.periodMonth(), e.facilityId());
            events.publish(ctx, e.facilityId(), p.id(), "payslip", "workforce.payslip.generated", "{\"payslipId\":\"" + p.id() + "\",\"period\":\"" + p.periodMonth() + "\"}");
            audit.record(ctx, e.facilityId(), "GENERATE_PAYSLIP", p.id(), "Generated payslip " + p.id());
            remember(ctx, key, "payslip|" + in, p.id());
            return repo.findPayslip(ctx.tenantId(), p.id(), false).orElseThrow();
        });
    }

    /**
     * Generates a DRAFT payslip from the clinic's OWN pay configuration (D834): the version in force on the FIRST day of the pay period, and the statutory parameter set in force on that day.
     * Fails closed (422 PAY_NOT_CONFIGURED, nothing written) when the employee has no configuration or no base salary can be worked out. The payslip keeps the amounts it used (they are
     * frozen by the database) and records which pay-configuration version and statutory set produced them. Bonus, other allowances, fixed deductions and overtime are recorded with the source
     * but are NOT part of the statutory calculation (D838): the calculation and its golden vectors are unchanged.
     */
    public Payslip generateFromConfig(TenantContext ctx, PayslipRequestInput in, String key) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "payslip-cfg|" + in);
            if (replay != null) return repo.findPayslip(ctx.tenantId(), replay, false).orElseThrow();
            if (in.periodMonth() == null || !in.periodMonth().matches("^[0-9]{4}-(0[1-9]|1[0-2])$")) throw new WorkforceException(Kind.INVALID, "periodMonth must be yyyy-MM");
            Employee e = loadEmployee(ctx, in.employeeId(), false);
            if (repo.payslipExists(ctx.tenantId(), e.id(), in.periodMonth())) throw new WorkforceException(Kind.INVALID, "a payslip already exists for this employee and month");
            if (payConfig == null) throw new WorkforceException(Kind.PAY_NOT_CONFIGURED, "salary configuration is not available");
            YearMonth period = YearMonth.parse(in.periodMonth());
            LocalDate firstDay = period.atDay(1);
            var resolved = payConfig.resolve(ctx.tenantId(), e.id(), firstDay).orElseThrow(() -> new WorkforceException(Kind.PAY_NOT_CONFIGURED, "no APPROVED pay configuration is in force for this employee on " + firstDay + ": configure the salary and have a second person approve it first"));
            if (resolved.baseSalaryXaf() == null) throw new WorkforceException(Kind.PAY_NOT_CONFIGURED, "no base salary is configured for this employee on " + firstDay + " (the grade has no scale amount in force)");
            String method = in.paymentMethod() != null && !in.paymentMethod().isBlank() ? in.paymentMethod() : payConfig.settings(ctx.tenantId()).map(com.opeshealth.workforce.domain.PayConfig.Settings::defaultPaymentMethod).orElse(null);
            if (method == null) throw new WorkforceException(Kind.INVALID, "paymentMethod is required (or set a default payment method in the pay period settings)");
            var params = payrollParameters.effectiveFor(period);
            var k = resolved.config().c();
            long seq = repo.nextSequence(ctx.tenantId(), "payslip", in.periodMonth(), 1);
            Instant now = now();
            Payslip p = valid(() -> Payslip.draft(params, UUID.randomUUID().toString(), "PAIE-CM-" + in.periodMonth() + "-" + String.format("%03d", seq), e, in.periodMonth(), resolved.baseSalaryXaf(), k.onCallAllowanceXaf(),
                    k.clinicalRiskAllowanceXaf(), k.transportHousingAllowanceXaf(), method, ctx.actorId(), now));
            repo.insertPayslip(ctx.tenantId(), p);
            payConfig.insertSource(ctx.tenantId(), new com.opeshealth.workforce.domain.PayConfig.PaySource(p.id(), resolved.config().id(), resolved.config().versionNo(), resolved.config().effectiveFrom(), k.gradeCode(),
                    resolved.baseFromScale(), params.setId(), k.otherAllowancesXaf(), k.bonusXaf(), k.fixedDeductionsXaf(), k.overtimeRatePerHourXaf(), now));
            events.publish(ctx, e.facilityId(), p.id(), "payslip", "workforce.payslip.generated", "{\"payslipId\":\"" + p.id() + "\",\"period\":\"" + p.periodMonth() + "\"}");
            audit.record(ctx, e.facilityId(), "GENERATE_PAYSLIP", p.id(), "Generated payslip " + p.id() + " from pay configuration version " + resolved.config().versionNo() + " and statutory set " + params.setId());
            repo.attachToOpenRun(ctx.tenantId(), p.id(), p.periodMonth(), e.facilityId());   // joins the open draft run of its period, if any (else off-cycle)
            remember(ctx, key, "payslip-cfg|" + in, p.id());
            return repo.findPayslip(ctx.tenantId(), p.id(), false).orElseThrow();
        });
    }

    /** What a payslip used: the pay-configuration version and statutory set (empty for a payslip generated through a legacy path). */
    public java.util.Optional<com.opeshealth.workforce.domain.PayConfig.PaySource> paySource(TenantContext ctx, String payslipId) {
        requireRole(ctx, PAYSLIP_READ_ROLES);
        return tx.execute(ctx, () -> {
            repo.findPayslip(ctx.tenantId(), payslipId, false).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "payslip not found"));
            return payConfig == null ? java.util.Optional.<com.opeshealth.workforce.domain.PayConfig.PaySource>empty() : payConfig.source(ctx.tenantId(), payslipId);
        });
    }

    /** Role gates for the controller: checked BEFORE any header or body is parsed (403 first). */
    public void authorizePrepare(TenantContext ctx) { requireRole(ctx, ROLES); }
    public void authorizeCheck(TenantContext ctx) { requireRole(ctx, APPROVE_PAY_ROLES); }

    /** True when the reader may see personal identifiers on payslips (admin or HR); an accountant-only reader gets amounts without identifiers. */
    public static boolean seesPayslipIdentifiers(TenantContext ctx) { return ctx.roles().stream().anyMatch(PAYSLIP_PII_ROLES::contains); }

    /** draft -> submitted (maker). */
    public Payslip submit(TenantContext ctx, String id, long expectedVersion, String key) {
        requireRole(ctx, ROLES);
        return transition(ctx, id, expectedVersion, key, "submit", "submitted", "SUBMIT_PAYSLIP", p -> p.submitted(ctx.actorId(), now()), "Submitted payslip %s for approval");
    }

    /** submitted -> approved (checker; never the preparer). */
    public Payslip approve(TenantContext ctx, String id, long expectedVersion, String key) {
        requireRole(ctx, APPROVE_PAY_ROLES);
        return transition(ctx, id, expectedVersion, key, "approve", "approved", "APPROVE_PAYSLIP", p -> p.approved(ctx.actorId(), now()), "Approved payslip %s (maker-checker)");
    }

    /** submitted -> draft with a reason (checker; never the preparer). */
    public Payslip reject(TenantContext ctx, String id, long expectedVersion, String reason, String key) {
        requireRole(ctx, APPROVE_PAY_ROLES);
        return transition(ctx, id, expectedVersion, key, "reject|" + reason, "rejected", "REJECT_PAYSLIP", p -> p.rejected(ctx.actorId(), reason, now()), "Rejected payslip %s back to draft");
    }

    /** approved -> paid (payment release; never the preparer). */
    public Payslip markPaid(TenantContext ctx, String id, long expectedVersion, String key) {
        requireRole(ctx, APPROVE_PAY_ROLES);
        return transition(ctx, id, expectedVersion, key, "pay", "paid", "PAY_PAYSLIP", p -> p.paid(ctx.actorId(), now()), "Released payment of payslip %s");
    }

    public Payslip declareDipe(TenantContext ctx, String id) {
        requireRole(ctx, ROLES);
        return tx.execute(ctx, () -> {
            Payslip before = repo.findPayslip(ctx.tenantId(), id, true).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "payslip not found"));
            Payslip after = valid(before::withDipeDeclared);
            if (!repo.savePayslip(ctx.tenantId(), before, after)) throw new WorkforceException(Kind.VERSION_CONFLICT, "payslip changed concurrently");
            events.publish(ctx, null, id, "payslip", "workforce.payslip.dipe_declared", "{\"payslipId\":\"" + id + "\"}");
            audit.record(ctx, null, "DECLARE_CNPS_DIPE", id, "Declared CNPS DIPE for payslip " + id);
            return repo.findPayslip(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    private Payslip transition(TenantContext ctx, String id, long expectedVersion, String key, String step, String event, String auditAction, java.util.function.Function<Payslip, Payslip> f, String auditDetail) {
        String material = "payslip-" + step + "|" + id + "|" + expectedVersion;
        return tx.execute(ctx, () -> {
            if (replay(ctx, key, material) != null) return repo.findPayslip(ctx.tenantId(), id, false).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "payslip not found"));
            Payslip before = repo.findPayslip(ctx.tenantId(), id, true).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "payslip not found"));
            if (before.version() != expectedVersion) throw new WorkforceException(Kind.VERSION_CONFLICT, "payslip version is " + before.version() + ", not " + expectedVersion);
            if (before.inRun()) throw new WorkforceException(Kind.STATE_CONFLICT, "this payslip belongs to payroll run " + before.extras().runId() + ": it is submitted, approved and paid with its run (only off-cycle payslips move one by one)");
            Payslip after = valid(() -> f.apply(before));
            if (!repo.savePayslip(ctx.tenantId(), before, after)) throw new WorkforceException(Kind.VERSION_CONFLICT, "payslip changed concurrently");
            events.publish(ctx, null, id, "payslip", "workforce.payslip." + event, "{\"payslipId\":\"" + id + "\",\"actor\":\"" + ctx.actorId().replace("\"", "") + "\"}");
            audit.record(ctx, null, auditAction, id, String.format(auditDetail, id) + " (preparer " + before.generatedByActor() + ")");
            remember(ctx, key, material, id);
            return repo.findPayslip(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Payslip getPayslip(TenantContext ctx, String id) {
        requireRole(ctx, PAYSLIP_READ_ROLES);
        return tx.execute(ctx, () -> repo.findPayslip(ctx.tenantId(), id, false).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "payslip not found")));
    }

    public Page<Payslip> payslips(TenantContext ctx, String employeeId, String periodMonth, PayslipStatus status, String cursor, int limit) {
        requireRole(ctx, PAYSLIP_READ_ROLES);
        return tx.execute(ctx, () -> repo.payslips(ctx.tenantId(), employeeId, periodMonth, status, cursor, bounded(limit)));
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------
    private Employee loadEmployee(TenantContext ctx, String id, boolean forUpdate) {
        Employee e = repo.findEmployee(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "employee not found"));
        requireFacility(ctx, e.facilityId());
        return e;
    }

    private String replay(TenantContext ctx, String key, String material) {
        if (key == null || idempotency == null) return null;
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return null;
        if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new WorkforceException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return prior.get().resultId();
    }

    private void remember(TenantContext ctx, String key, String material, String resultId) {
        if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), resultId);
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (SeparationOfDutiesException e) {
            throw new WorkforceException(Kind.SEPARATION_OF_DUTIES, e.getMessage());
        } catch (StaffValidationException e) {
            throw new WorkforceException(Kind.INVALID, e.getMessage());
        }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new WorkforceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx) { requireRole(ctx, ROLES); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new WorkforceException(Kind.FORBIDDEN, "role not permitted");
    }
}
