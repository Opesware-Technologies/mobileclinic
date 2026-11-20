package com.opeshealth.workforce.infrastructure;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.WorkforceRepository;
import com.opeshealth.workforce.domain.CameroonPayroll;
import com.opeshealth.workforce.domain.Shifts.Shift;
import com.opeshealth.workforce.domain.Shifts.ShiftStatus;
import com.opeshealth.workforce.domain.Staff.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

public class JdbcWorkforceRepository implements WorkforceRepository {
    private final JdbcTemplate jdbc;

    public JdbcWorkforceRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }
    private static java.sql.Date d(LocalDate x) { return x == null ? null : java.sql.Date.valueOf(x); }
    private static LocalDate ld(java.sql.Date x) { return x == null ? null : x.toLocalDate(); }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    private <T> Page<T> page(StringBuilder sql, List<Object> args, String col, String cursor, int limit, RowMapper<T> m, Function<T, String> id, Function<T, Instant> at) {
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (").append(col).append(", id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by ").append(col).append(" desc, id desc limit ?");
        args.add(limit + 1);
        List<T> rows = new ArrayList<>(jdbc.query(sql.toString(), m, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            T last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((at.apply(last) + "|" + id.apply(last)).getBytes());
        }
        return new Page<>(rows, next);
    }

    @Override
    public long nextSequence(String t, String name, String scope, long start) {
        jdbc.update("insert into workforce.sequence_counter (tenant_id, name, scope, next_value) values (?,?,?,?) on conflict (tenant_id, name, scope) do nothing", t, name, scope, start);
        Long used = jdbc.queryForObject("update workforce.sequence_counter set next_value = next_value + 1 where tenant_id = ? and name = ? and scope = ? returning next_value - 1", Long.class, t, name, scope);
        return used;
    }

    // ---- staff -----------------------------------------------------------------------------------------------------------
    private static final String EMP = "id, facility_id, employee_number, full_name, role, system_app_role, department, contract_type, onmc_license_number, license_expiry_date, hire_date, phone, email, status, emergency_contact, last_appraisal_score, annual_leave_days_remaining, assigned_ward, cnps_matricule, created_by_actor, created_at, version, staff_id, staff_role_code";

    private static Employee employee(ResultSet rs, int n) throws SQLException {
        int score = rs.getInt("last_appraisal_score");
        Integer sc = rs.wasNull() ? null : score;
        return new Employee(rs.getString("id"), rs.getString("facility_id"), rs.getString("employee_number"), rs.getString("full_name"), Role.fromDb(rs.getString("role")), SystemRole.fromDb(rs.getString("system_app_role")),
                Department.fromDb(rs.getString("department")), Contract.fromDb(rs.getString("contract_type")), rs.getString("onmc_license_number"), ld(rs.getDate("license_expiry_date")), ld(rs.getDate("hire_date")),
                rs.getString("phone"), rs.getString("email"), Lifecycle.fromDb(rs.getString("status")), rs.getString("emergency_contact"), sc, rs.getInt("annual_leave_days_remaining"), rs.getString("assigned_ward"),
                rs.getString("cnps_matricule"), rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant(), rs.getLong("version"), rs.getString("staff_id"), rs.getString("staff_role_code"));
    }

    @Override
    public void insertEmployee(String t, Employee e) {
        jdbc.update("insert into workforce.staff_employee (tenant_id, id, facility_id, employee_number, full_name, role, system_app_role, department, contract_type, onmc_license_number, license_expiry_date, hire_date, phone, email, status, emergency_contact, last_appraisal_score, annual_leave_days_remaining, assigned_ward, cnps_matricule, created_by_actor, created_at, version, staff_role_code) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, e.id(), e.facilityId(), e.employeeNumber(), e.fullName(), e.role().db(), e.systemRole().db(), e.department().db(), e.contract().db(), e.onmcLicenseNumber(), d(e.licenseExpiryDate()), d(e.hireDate()), e.phone(), e.email(),
                e.status().db(), e.emergencyContact(), e.lastAppraisalScore(), e.annualLeaveDaysRemaining(), e.assignedWard(), e.cnpsMatricule(), e.createdByActor(), ts(e.createdAt()), e.version(), e.staffRoleCode());
    }

    @Override
    public Optional<Employee> findEmployee(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + EMP + " from workforce.staff_employee where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcWorkforceRepository::employee, t, id).stream().findFirst();
    }

    @Override
    public boolean saveEmployee(String t, Employee before, Employee a) {
        return jdbc.update("update workforce.staff_employee set full_name = ?, role = ?, system_app_role = ?, department = ?, contract_type = ?, onmc_license_number = ?, license_expiry_date = ?, hire_date = ?, phone = ?, email = ?, status = ?, "
                        + "emergency_contact = ?, last_appraisal_score = ?, annual_leave_days_remaining = ?, assigned_ward = ?, cnps_matricule = ?, staff_role_code = coalesce(?, staff_role_code), version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.fullName(), a.role().db(), a.systemRole().db(), a.department().db(), a.contract().db(), a.onmcLicenseNumber(), d(a.licenseExpiryDate()), d(a.hireDate()), a.phone(), a.email(), a.status().db(), a.emergencyContact(),
                a.lastAppraisalScore(), a.annualLeaveDaysRemaining(), a.assignedWard(), a.cnpsMatricule(), a.staffRoleCode(), t, a.id(), before.version()) > 0;
    }

    @Override
    public Page<Employee> employees(String t, Lifecycle status, Department department, String q, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + EMP + " from workforce.staff_employee where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        if (department != null) { sql.append(" and department = ?"); args.add(department.db()); }
        if (q != null) {
            String like = "%" + q.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            sql.append(" and (lower(full_name) like ? or lower(employee_number) like ? or lower(staff_id) like ?)");
            args.add(like); args.add(like); args.add(like);
        }
        scope(sql, args, facilityScope);
        return page(sql, args, "created_at", cursor, limit, JdbcWorkforceRepository::employee, Employee::id, Employee::createdAt);
    }

    // ---- payslips --------------------------------------------------------------------------------------------------------
    private static final String PS = "id, payslip_number, employee_id, employee_number, employee_name, role, department, contract_type, cnps_matricule, period_month, base_salary_xaf, on_call_allowance_xaf, clinical_risk_allowance_xaf, "
            + "transport_housing_allowance_xaf, gross_salary_xaf, cnps_pvid_employee_xaf, irpp_tax_xaf, cac_surtax_xaf, credit_foncier_employee_xaf, rav_tax_xaf, tdl_tax_xaf, total_employee_deductions_xaf, cnps_family_allowance_employer_xaf, "
            + "cnps_pvid_employer_xaf, cnps_work_injury_employer_xaf, total_employer_cnps_xaf, net_payable_xaf, payment_method, dipe_declared, status, generated_by_actor, approved_by_actor, paid_at, generated_at, version, "
            + "submitted_by_actor, submitted_at, approved_at, paid_by_actor, rejection_reason, rejected_by_actor, rejected_at, run_id, adjustment_earnings_xaf, adjustment_deductions_xaf";

    private static Payslip payslip(ResultSet rs, int n) throws SQLException {
        var calc = new CameroonPayroll.Result(rs.getLong("gross_salary_xaf"), rs.getLong("cnps_pvid_employee_xaf"), rs.getLong("irpp_tax_xaf"), rs.getLong("cac_surtax_xaf"), rs.getLong("credit_foncier_employee_xaf"), rs.getLong("rav_tax_xaf"),
                rs.getLong("tdl_tax_xaf"), rs.getLong("total_employee_deductions_xaf"), rs.getLong("cnps_family_allowance_employer_xaf"), rs.getLong("cnps_pvid_employer_xaf"), rs.getLong("cnps_work_injury_employer_xaf"),
                rs.getLong("total_employer_cnps_xaf"), rs.getLong("net_payable_xaf"));
        return new Payslip(rs.getString("id"), rs.getString("payslip_number"), rs.getString("employee_id"), rs.getString("employee_number"), rs.getString("employee_name"), rs.getString("role"), rs.getString("department"),
                rs.getString("contract_type"), rs.getString("cnps_matricule"), rs.getString("period_month"), rs.getLong("base_salary_xaf"), rs.getLong("on_call_allowance_xaf"), rs.getLong("clinical_risk_allowance_xaf"),
                rs.getLong("transport_housing_allowance_xaf"), calc, rs.getString("payment_method"), rs.getBoolean("dipe_declared"), PayslipStatus.fromDb(rs.getString("status")), rs.getString("generated_by_actor"),
                rs.getString("approved_by_actor"), inst(rs.getTimestamp("paid_at")), rs.getTimestamp("generated_at").toInstant(), rs.getLong("version"),
                new Payslip.Workflow(rs.getString("submitted_by_actor"), inst(rs.getTimestamp("submitted_at")), inst(rs.getTimestamp("approved_at")), rs.getString("paid_by_actor"), rs.getString("rejection_reason"),
                        rs.getString("rejected_by_actor"), inst(rs.getTimestamp("rejected_at"))),
                new Payslip.Extras(rs.getString("run_id"), rs.getLong("adjustment_earnings_xaf"), rs.getLong("adjustment_deductions_xaf")));
    }

    @Override
    public void insertPayslip(String t, Payslip p) {
        var c = p.calc();
        jdbc.update("insert into workforce.payslip (tenant_id, id, payslip_number, employee_id, employee_number, employee_name, role, department, contract_type, cnps_matricule, period_month, base_salary_xaf, on_call_allowance_xaf, clinical_risk_allowance_xaf, "
                        + "transport_housing_allowance_xaf, gross_salary_xaf, cnps_pvid_employee_xaf, irpp_tax_xaf, cac_surtax_xaf, credit_foncier_employee_xaf, rav_tax_xaf, tdl_tax_xaf, total_employee_deductions_xaf, cnps_family_allowance_employer_xaf, "
                        + "cnps_pvid_employer_xaf, cnps_work_injury_employer_xaf, total_employer_cnps_xaf, net_payable_xaf, payment_method, dipe_declared, status, generated_by_actor, generated_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, p.id(), p.payslipNumber(), p.employeeId(), p.employeeNumber(), p.employeeName(), p.role(), p.department(), p.contractType(), p.cnpsMatricule(), p.periodMonth(), p.baseSalaryXaf(), p.onCallAllowanceXaf(),
                p.clinicalRiskAllowanceXaf(), p.transportHousingAllowanceXaf(), (long) c.grossSalaryXaf(), (long) c.cnpsPvidEmployeeXaf(), (long) c.irppTaxXaf(), (long) c.cacSurtaxXaf(), (long) c.creditFoncierEmployeeXaf(), (long) c.ravTaxXaf(),
                (long) c.tdlTaxXaf(), (long) c.totalEmployeeDeductionsXaf(), (long) c.cnpsFamilyAllowanceEmployerXaf(), (long) c.cnpsPvidEmployerXaf(), (long) c.cnpsWorkInjuryEmployerXaf(), (long) c.totalEmployerCnpsXaf(),
                (long) c.netPayableXaf(), p.paymentMethod(), p.dipeDeclared(), p.status().db(), p.generatedByActor(), ts(p.generatedAt()), p.version());
    }

    @Override
    public boolean payslipExists(String t, String employeeId, String periodMonth) {
        Integer n = jdbc.queryForObject("select count(*) from workforce.payslip where tenant_id = ? and employee_id = ? and period_month = ?", Integer.class, t, employeeId, periodMonth);
        return n != null && n > 0;
    }

    @Override
    public Optional<Payslip> findPayslip(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + PS + " from workforce.payslip where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcWorkforceRepository::payslip, t, id).stream().findFirst();
    }

    @Override
    public boolean savePayslip(String t, Payslip before, Payslip a) {
        var w = a.workflow();
        return jdbc.update("update workforce.payslip set status = ?, approved_by_actor = ?, paid_at = ?, dipe_declared = ?, submitted_by_actor = ?, submitted_at = ?, approved_at = ?, paid_by_actor = ?, rejection_reason = ?, "
                        + "rejected_by_actor = ?, rejected_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.status().db(), a.approvedByActor(), ts(a.paidAt()), a.dipeDeclared(), w.submittedByActor(), ts(w.submittedAt()), ts(w.approvedAt()), w.paidByActor(), w.rejectionReason(), w.rejectedByActor(), ts(w.rejectedAt()),
                t, a.id(), before.version()) > 0;
    }

    @Override
    public boolean savePayslipAmounts(String t, Payslip before, Payslip a) {
        var c = a.calc();
        var x = a.extras();
        return jdbc.update("update workforce.payslip set gross_salary_xaf = ?, cnps_pvid_employee_xaf = ?, irpp_tax_xaf = ?, cac_surtax_xaf = ?, credit_foncier_employee_xaf = ?, rav_tax_xaf = ?, tdl_tax_xaf = ?, "
                        + "total_employee_deductions_xaf = ?, cnps_family_allowance_employer_xaf = ?, cnps_pvid_employer_xaf = ?, cnps_work_injury_employer_xaf = ?, total_employer_cnps_xaf = ?, net_payable_xaf = ?, "
                        + "adjustment_earnings_xaf = ?, adjustment_deductions_xaf = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and status = 'draft'",
                (long) c.grossSalaryXaf(), (long) c.cnpsPvidEmployeeXaf(), (long) c.irppTaxXaf(), (long) c.cacSurtaxXaf(), (long) c.creditFoncierEmployeeXaf(), (long) c.ravTaxXaf(), (long) c.tdlTaxXaf(),
                (long) c.totalEmployeeDeductionsXaf(), (long) c.cnpsFamilyAllowanceEmployerXaf(), (long) c.cnpsPvidEmployerXaf(), (long) c.cnpsWorkInjuryEmployerXaf(), (long) c.totalEmployerCnpsXaf(), (long) c.netPayableXaf(),
                x.adjustmentEarningsXaf(), x.adjustmentDeductionsXaf(), t, a.id(), before.version()) > 0;
    }

    @Override
    public Page<Payslip> payslips(String t, String employeeId, String periodMonth, PayslipStatus status, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + PS + " from workforce.payslip where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (employeeId != null) { sql.append(" and employee_id = ?"); args.add(employeeId); }
        if (periodMonth != null) { sql.append(" and period_month = ?"); args.add(periodMonth); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        return page(sql, args, "generated_at", cursor, limit, JdbcWorkforceRepository::payslip, Payslip::id, Payslip::generatedAt);
    }

    @Override
    public void ensureSequenceAtLeast(String t, String name, String scope, long nextValue) {
        jdbc.update("insert into workforce.sequence_counter (tenant_id, name, scope, next_value) values (?,?,?,?) on conflict (tenant_id, name, scope) do update set next_value = greatest(workforce.sequence_counter.next_value, excluded.next_value)",
                t, name, scope, nextValue);
    }

    @Override
    public boolean employeeNumberTaken(String t, String number) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from workforce.staff_employee where tenant_id = ? and employee_number = ?)", Boolean.class, t, number));
    }

    @Override
    public boolean payslipNumberTaken(String t, String number) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from workforce.payslip where tenant_id = ? and payslip_number = ?)", Boolean.class, t, number));
    }

    // ---- payroll runs and adjustments ---------------------------------------------------------------------------------------
    private static final String RUN = "id, run_number, facility_id, period_month, status, prepared_by_actor, prepared_at, submitted_by_actor, submitted_at, approved_by_actor, approved_at, paid_by_actor, paid_at, "
            + "rejection_reason, rejected_by_actor, rejected_at, headcount, gross_total_xaf, employee_deductions_total_xaf, employer_contributions_total_xaf, net_total_xaf, version";

    private static com.opeshealth.workforce.domain.PayrollRuns.Run run(ResultSet rs, int n) throws SQLException {
        int hc = rs.getInt("headcount");
        var totals = rs.wasNull() ? null : new com.opeshealth.workforce.domain.PayrollRuns.Totals(hc, rs.getLong("gross_total_xaf"), rs.getLong("employee_deductions_total_xaf"), rs.getLong("employer_contributions_total_xaf"), rs.getLong("net_total_xaf"));
        return new com.opeshealth.workforce.domain.PayrollRuns.Run(rs.getString("id"), rs.getString("run_number"), rs.getString("facility_id"), rs.getString("period_month"), PayslipStatus.fromDb(rs.getString("status")),
                rs.getString("prepared_by_actor"), inst(rs.getTimestamp("prepared_at")), rs.getString("submitted_by_actor"), inst(rs.getTimestamp("submitted_at")), rs.getString("approved_by_actor"), inst(rs.getTimestamp("approved_at")),
                rs.getString("paid_by_actor"), inst(rs.getTimestamp("paid_at")), rs.getString("rejection_reason"), rs.getString("rejected_by_actor"), inst(rs.getTimestamp("rejected_at")), totals, rs.getLong("version"));
    }

    @Override
    public void insertRun(String t, com.opeshealth.workforce.domain.PayrollRuns.Run r) {
        jdbc.update("insert into workforce.payroll_run (tenant_id, id, run_number, facility_id, period_month, status, prepared_by_actor, prepared_at, version) values (?,?,?,?,?,?,?,?,?)",
                t, r.id(), r.runNumber(), r.facilityId(), r.periodMonth(), r.status().db(), r.preparedByActor(), ts(r.preparedAt()), r.version());
    }

    @Override
    public Optional<com.opeshealth.workforce.domain.PayrollRuns.Run> findRun(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + RUN + " from workforce.payroll_run where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcWorkforceRepository::run, t, id).stream().findFirst();
    }

    @Override
    public boolean saveRun(String t, com.opeshealth.workforce.domain.PayrollRuns.Run before, com.opeshealth.workforce.domain.PayrollRuns.Run a) {
        var x = a.frozenTotals();
        return jdbc.update("update workforce.payroll_run set status = ?, submitted_by_actor = ?, submitted_at = ?, approved_by_actor = ?, approved_at = ?, paid_by_actor = ?, paid_at = ?, rejection_reason = ?, rejected_by_actor = ?, "
                        + "rejected_at = ?, headcount = ?, gross_total_xaf = ?, employee_deductions_total_xaf = ?, employer_contributions_total_xaf = ?, net_total_xaf = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.status().db(), a.submittedByActor(), ts(a.submittedAt()), a.approvedByActor(), ts(a.approvedAt()), a.paidByActor(), ts(a.paidAt()), a.rejectionReason(), a.rejectedByActor(), ts(a.rejectedAt()),
                x == null ? null : x.headcount(), x == null ? null : x.grossXaf(), x == null ? null : x.employeeDeductionsXaf(), x == null ? null : x.employerContributionsXaf(), x == null ? null : x.netXaf(),
                t, a.id(), before.version()) > 0;
    }

    @Override
    public boolean runExists(String t, String facilityId, String periodMonth) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from workforce.payroll_run where tenant_id = ? and coalesce(facility_id, '') = coalesce(?, '') and period_month = ?)", Boolean.class, t, facilityId, periodMonth));
    }

    @Override
    public Page<com.opeshealth.workforce.domain.PayrollRuns.Run> runs(String t, String periodMonth, PayslipStatus status, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + RUN + " from workforce.payroll_run where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (periodMonth != null) { sql.append(" and period_month = ?"); args.add(periodMonth); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, facilityScope);
        return page(sql, args, "prepared_at", cursor, limit, JdbcWorkforceRepository::run, com.opeshealth.workforce.domain.PayrollRuns.Run::id, com.opeshealth.workforce.domain.PayrollRuns.Run::preparedAt);
    }

    @Override
    public int attachDraftPayslips(String t, String runId, String periodMonth, String facilityId) {
        return jdbc.update("update workforce.payslip p set run_id = ?, version = version + 1 where p.tenant_id = ? and p.period_month = ? and p.status = 'draft' and p.run_id is null"
                + " and (?::varchar is null or exists (select 1 from workforce.staff_employee e where e.tenant_id = p.tenant_id and e.id = p.employee_id and e.facility_id = ?))", runId, t, periodMonth, facilityId, facilityId);
    }

    @Override
    public void attachToOpenRun(String t, String payslipId, String periodMonth, String employeeFacilityId) {
        jdbc.update("update workforce.payslip set run_id = (select r.id from workforce.payroll_run r where r.tenant_id = ? and r.period_month = ? and r.status = 'draft' and (r.facility_id = ? or r.facility_id is null) "
                + "order by r.facility_id nulls last limit 1), version = version + 1 where tenant_id = ? and id = ? and run_id is null and status = 'draft' "
                + "and exists (select 1 from workforce.payroll_run r where r.tenant_id = ? and r.period_month = ? and r.status = 'draft' and (r.facility_id = ? or r.facility_id is null))",
                t, periodMonth, employeeFacilityId, t, payslipId, t, periodMonth, employeeFacilityId);
    }

    @Override
    public List<Payslip> runPayslips(String t, String runId, boolean forUpdate) {
        return jdbc.query("select " + PS + " from workforce.payslip where tenant_id = ? and run_id = ? order by payslip_number" + (forUpdate ? " for update" : ""), JdbcWorkforceRepository::payslip, t, runId);
    }

    @Override
    public com.opeshealth.workforce.domain.PayrollRuns.Totals runTotals(String t, String runId) {
        return jdbc.queryForObject("select count(*), coalesce(sum(gross_salary_xaf), 0), coalesce(sum(total_employee_deductions_xaf + adjustment_deductions_xaf), 0), coalesce(sum(total_employer_cnps_xaf), 0), "
                + "coalesce(sum(net_payable_xaf), 0) from workforce.payslip where tenant_id = ? and run_id = ?",
                (rs, n) -> new com.opeshealth.workforce.domain.PayrollRuns.Totals(rs.getInt(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5)), t, runId);
    }

    private static final String ADJ = "id, payslip_id, kind, adjustment_type, amount_xaf, reason, related_payslip_id, created_by_actor, created_at, removed_by_actor, removed_at, removal_reason";

    private static com.opeshealth.workforce.domain.PayrollRuns.Adjustment adjustment(ResultSet rs, int n) throws SQLException {
        return new com.opeshealth.workforce.domain.PayrollRuns.Adjustment(rs.getString("id"), rs.getString("payslip_id"), com.opeshealth.workforce.domain.PayrollRuns.AdjustmentKind.fromDb(rs.getString("kind")),
                com.opeshealth.workforce.domain.PayrollRuns.AdjustmentType.fromDb(rs.getString("adjustment_type")), rs.getLong("amount_xaf"), rs.getString("reason"), rs.getString("related_payslip_id"),
                rs.getString("created_by_actor"), inst(rs.getTimestamp("created_at")), rs.getString("removed_by_actor"), inst(rs.getTimestamp("removed_at")), rs.getString("removal_reason"));
    }

    @Override
    public void insertAdjustment(String t, com.opeshealth.workforce.domain.PayrollRuns.Adjustment a) {
        jdbc.update("insert into workforce.payroll_adjustment (tenant_id, id, payslip_id, kind, adjustment_type, amount_xaf, reason, related_payslip_id, created_by_actor, created_at) values (?,?,?,?,?,?,?,?,?,?)",
                t, a.id(), a.payslipId(), a.kind().db(), a.type().db(), a.amountXaf(), a.reason(), a.relatedPayslipId(), a.createdByActor(), ts(a.createdAt()));
    }

    @Override
    public Optional<com.opeshealth.workforce.domain.PayrollRuns.Adjustment> findAdjustment(String t, String id) {
        return jdbc.query("select " + ADJ + " from workforce.payroll_adjustment where tenant_id = ? and id = ?", JdbcWorkforceRepository::adjustment, t, id).stream().findFirst();
    }

    @Override
    public boolean removeAdjustment(String t, String id, String actor, Instant at, String reason) {
        return jdbc.update("update workforce.payroll_adjustment set removed_by_actor = ?, removed_at = ?, removal_reason = ? where tenant_id = ? and id = ? and removed_by_actor is null", actor, ts(at), reason, t, id) > 0;
    }

    @Override
    public List<com.opeshealth.workforce.domain.PayrollRuns.Adjustment> adjustments(String t, String payslipId) {
        return jdbc.query("select " + ADJ + " from workforce.payroll_adjustment where tenant_id = ? and payslip_id = ? order by created_at, id", JdbcWorkforceRepository::adjustment, t, payslipId);
    }

    // ---- shifts ----------------------------------------------------------------------------------------------------------
    static final String SH = "id, facility_id, user_id, user_name, start_time, end_time, role, assigned_area, status, created_by_actor, created_at, version";

    static Shift shift(ResultSet rs, int n) throws SQLException {
        return new Shift(rs.getString("id"), rs.getString("facility_id"), rs.getString("user_id"), rs.getString("user_name"), rs.getTimestamp("start_time").toInstant(), rs.getTimestamp("end_time").toInstant(), rs.getString("role"),
                rs.getString("assigned_area"), ShiftStatus.fromDb(rs.getString("status")), rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public void insertShift(String t, Shift s) {
        jdbc.update("insert into workforce.shift (tenant_id, id, facility_id, user_id, user_name, start_time, end_time, role, assigned_area, status, created_by_actor, created_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, s.id(), s.facilityId(), s.userId(), s.userName(), ts(s.startTime()), ts(s.endTime()), s.role(), s.assignedArea(), s.status().db(), s.createdByActor(), ts(s.createdAt()), s.version());
    }

    @Override
    public Optional<Shift> findShift(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + SH + " from workforce.shift where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcWorkforceRepository::shift, t, id).stream().findFirst();
    }

    @Override
    public boolean saveShift(String t, Shift before, Shift a) {
        return jdbc.update("update workforce.shift set status = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?", a.status().db(), t, a.id(), before.version()) > 0;
    }

    @Override
    public boolean overlappingShiftExists(String t, String userId, Instant start, Instant end) {
        Integer n = jdbc.queryForObject("select count(*) from workforce.shift where tenant_id = ? and user_id = ? and status not in ('absent', 'reassigned') and tstzrange(start_time, end_time) && tstzrange(?::timestamptz, ?::timestamptz)", Integer.class, t, userId, ts(start), ts(end));
        return n != null && n > 0;
    }

    @Override
    public Page<Shift> shifts(String t, String userId, ShiftStatus status, Instant from, Instant to, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + SH + " from workforce.shift where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (userId != null) { sql.append(" and user_id = ?"); args.add(userId); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        if (from != null) { sql.append(" and end_time > ?"); args.add(ts(from)); }
        if (to != null) { sql.append(" and start_time < ?"); args.add(ts(to)); }
        scope(sql, args, facilityScope);
        return page(sql, args, "start_time", cursor, limit, JdbcWorkforceRepository::shift, Shift::id, Shift::startTime);
    }
}
