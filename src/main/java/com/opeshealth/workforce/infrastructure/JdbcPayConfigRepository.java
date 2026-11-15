package com.opeshealth.workforce.infrastructure;

import com.opeshealth.workforce.application.PayConfigRepository;
import com.opeshealth.workforce.domain.PayConfig.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcPayConfigRepository implements PayConfigRepository {
    private static final String CFG = "id, employee_id, version_no, effective_from, grade_code, base_salary_xaf, on_call_allowance_xaf, clinical_risk_allowance_xaf, transport_housing_allowance_xaf, other_allowances_xaf, "
            + "bonus_xaf, fixed_deductions_xaf, overtime_rate_per_hour_xaf, note, created_at, created_by";
    private static final String SCL = "id, grade_code, label, effective_from, base_salary_xaf, version_no, created_at, created_by";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final JdbcTemplate jdbc;

    public JdbcPayConfigRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static java.sql.Date d(LocalDate x) { return java.sql.Date.valueOf(x); }

    private static Config config(ResultSet rs, int n) throws SQLException { return config(rs, ""); }

    private static Config config(ResultSet rs, String p) throws SQLException {
        long base = rs.getLong(p + "base_salary_xaf");
        Long baseOrNull = rs.wasNull() ? null : base;
        return new Config(rs.getString(p + "id"), rs.getString(p + "employee_id"), rs.getInt(p + "version_no"), rs.getDate(p + "effective_from").toLocalDate(),
                new Components(rs.getString(p + "grade_code"), baseOrNull, rs.getLong(p + "on_call_allowance_xaf"), rs.getLong(p + "clinical_risk_allowance_xaf"), rs.getLong(p + "transport_housing_allowance_xaf"),
                        rs.getLong(p + "other_allowances_xaf"), rs.getLong(p + "bonus_xaf"), rs.getLong(p + "fixed_deductions_xaf"), rs.getLong(p + "overtime_rate_per_hour_xaf")),
                rs.getString(p + "note"), rs.getTimestamp(p + "created_at").toInstant(), rs.getString(p + "created_by"));
    }

    private static Scale scale(ResultSet rs, int n) throws SQLException {
        return new Scale(rs.getString("id"), rs.getString("grade_code"), rs.getString("label"), rs.getDate("effective_from").toLocalDate(), rs.getLong("base_salary_xaf"), rs.getInt("version_no"),
                rs.getTimestamp("created_at").toInstant(), rs.getString("created_by"));
    }

    // ---- scales ------------------------------------------------------------------------------------------------------------------
    @Override
    public Optional<Scale> latestScale(String t, String grade) {
        return jdbc.query("select " + SCL + " from workforce.pay_scale where tenant_id = ? and grade_code = ? order by effective_from desc, version_no desc limit 1", JdbcPayConfigRepository::scale, t, grade).stream().findFirst();
    }

    @Override
    public Optional<Scale> scaleInForce(String t, String grade, LocalDate on) {
        return jdbc.query("select " + SCL + " from workforce.pay_scale where tenant_id = ? and grade_code = ? and approval_id is not null and effective_from <= ? order by effective_from desc, version_no desc limit 1", JdbcPayConfigRepository::scale, t, grade, d(on)).stream().findFirst();
    }

    @Override
    public boolean gradeExists(String t, String grade) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from workforce.pay_scale where tenant_id = ? and grade_code = ? and approval_id is not null)", Boolean.class, t, grade));
    }

    @Override
    public void insertScale(String t, Scale s, String approvalId) {
        jdbc.update("insert into workforce.pay_scale (tenant_id, id, grade_code, label, effective_from, base_salary_xaf, version_no, created_at, created_by, approval_id) values (?,?,?,?,?,?,?,?,?,?)",
                t, s.id(), s.gradeCode(), s.label(), d(s.effectiveFrom()), s.baseSalaryXaf(), s.versionNo(), Timestamp.from(s.createdAt()), s.createdBy(), approvalId);
    }

    @Override
    public boolean gradePending(String t, String grade) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from workforce.pay_change where tenant_id = ? and kind = 'scale' and subject_key = ? and status = 'draft')", Boolean.class, t, grade));
    }

    @Override
    public List<Scale> scales(String t, LocalDate on, boolean history) {
        if (history) return jdbc.query("select " + SCL + " from workforce.pay_scale where tenant_id = ? order by grade_code, effective_from desc, version_no desc", JdbcPayConfigRepository::scale, t);
        return jdbc.query("select distinct on (grade_code) " + SCL + " from workforce.pay_scale where tenant_id = ? and approval_id is not null and effective_from <= ? order by grade_code, effective_from desc, version_no desc", JdbcPayConfigRepository::scale, t, d(on));
    }

    // ---- employee configuration -----------------------------------------------------------------------------------------------------
    private static EmployeeRef ref(ResultSet rs, int n) throws SQLException {
        return new EmployeeRef(rs.getString("id"), rs.getString("employee_number"), rs.getString("full_name"), rs.getString("facility_id"), "offboarded".equals(rs.getString("status")));
    }

    @Override
    public Optional<EmployeeRef> employee(String t, String id) {
        return jdbc.query("select id, employee_number, full_name, facility_id, status from workforce.staff_employee where tenant_id = ? and id = ?", JdbcPayConfigRepository::ref, t, id).stream().findFirst();
    }

    @Override
    public Optional<EmployeeRef> employeeByNumber(String t, String number) {
        return jdbc.query("select id, employee_number, full_name, facility_id, status from workforce.staff_employee where tenant_id = ? and employee_number = ?", JdbcPayConfigRepository::ref, t, number).stream().findFirst();
    }

    @Override
    public Optional<Config> latestVersion(String t, String employeeId) {
        return jdbc.query("select " + CFG + " from workforce.employee_pay_config where tenant_id = ? and employee_id = ? order by version_no desc limit 1", JdbcPayConfigRepository::config, t, employeeId).stream().findFirst();
    }

    @Override
    public Optional<Config> latestAtDate(String t, String employeeId, LocalDate on) {
        return jdbc.query("select " + CFG + " from workforce.employee_pay_config where tenant_id = ? and employee_id = ? and approval_id is not null and effective_from = ? order by version_no desc limit 1", JdbcPayConfigRepository::config, t, employeeId, d(on)).stream().findFirst();
    }

    @Override
    public void insertConfig(String t, Config c, String approvalId) {
        var k = c.c();
        jdbc.update("insert into workforce.employee_pay_config (tenant_id, " + CFG + ", approval_id) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, c.id(), c.employeeId(), c.versionNo(), d(c.effectiveFrom()), k.gradeCode(), k.baseSalaryXaf(),
                k.onCallAllowanceXaf(), k.clinicalRiskAllowanceXaf(), k.transportHousingAllowanceXaf(), k.otherAllowancesXaf(), k.bonusXaf(), k.fixedDeductionsXaf(), k.overtimeRatePerHourXaf(), c.note(), Timestamp.from(c.createdAt()), c.createdBy(), approvalId);
    }

    @Override
    public List<Config> history(String t, String employeeId) {
        return jdbc.query("select " + CFG + " from workforce.employee_pay_config where tenant_id = ? and employee_id = ? order by version_no desc", JdbcPayConfigRepository::config, t, employeeId);
    }

    private static final String ROWS = "select e.id as e_id, e.employee_number, e.full_name, e.facility_id, c.id, c.employee_id, c.version_no, c.effective_from, c.grade_code, c.base_salary_xaf, c.on_call_allowance_xaf, c.clinical_risk_allowance_xaf, "
            + "c.transport_housing_allowance_xaf, c.other_allowances_xaf, c.bonus_xaf, c.fixed_deductions_xaf, c.overtime_rate_per_hour_xaf, c.note, c.created_at, c.created_by, "
            + "(select s.base_salary_xaf from workforce.pay_scale s where s.tenant_id = e.tenant_id and s.grade_code = c.grade_code and s.approval_id is not null and s.effective_from <= ? order by s.effective_from desc, s.version_no desc limit 1) as scale_base "
            + "from workforce.staff_employee e left join lateral (select * from workforce.employee_pay_config p where p.tenant_id = e.tenant_id and p.employee_id = e.id and p.approval_id is not null and p.effective_from <= ? "
            + "order by p.effective_from desc, p.version_no desc limit 1) c on true where e.tenant_id = ? and e.status <> 'offboarded'";

    private static Row row(ResultSet rs, int n) throws SQLException {
        Config cfg = rs.getString("id") == null ? null : config(rs, "");
        long sb = rs.getLong("scale_base");
        Long scaleBase = rs.wasNull() ? null : sb;
        return new Row(rs.getString("e_id"), rs.getString("employee_number"), rs.getString("full_name"), rs.getString("facility_id"), cfg, scaleBase);
    }

    @Override
    public List<Row> rows(String t, LocalDate on) {
        return jdbc.query(ROWS + " order by e.employee_number", JdbcPayConfigRepository::row, d(on), d(on), t);
    }

    @Override
    public Optional<Row> row(String t, String employeeId, LocalDate on) {
        return jdbc.query(ROWS + " and e.id = ?", JdbcPayConfigRepository::row, d(on), d(on), t, employeeId).stream().findFirst();
    }

    // ---- maker-checker ---------------------------------------------------------------------------------------------------------
    private static final String CHG = "id, kind, subject_key, payload::text as payload, status, maker, made_at, checker, decided_at, decision_note, applied_ref";

    private static PayChange change(ResultSet rs, int n) throws SQLException {
        Timestamp d = rs.getTimestamp("decided_at");
        try {
            return new PayChange(rs.getString("id"), rs.getString("kind"), rs.getString("subject_key"), JSON.readValue(rs.getString("payload"), new TypeReference<java.util.Map<String, Object>>() {}), rs.getString("status"), rs.getString("maker"),
                    rs.getTimestamp("made_at").toInstant(), rs.getString("checker"), d == null ? null : d.toInstant(), rs.getString("decision_note"), rs.getString("applied_ref"));
        } catch (java.io.IOException e) { throw new SQLException(e); }
    }

    @Override
    public void insertChange(String t, PayChange c) {
        try {
            jdbc.update("insert into workforce.pay_change (tenant_id, id, kind, subject_key, payload, status, maker, made_at) values (?,?,?,?,?::jsonb,'draft',?,?)", t, c.id(), c.kind(), c.subjectKey(), JSON.writeValueAsString(c.payload()), c.maker(), Timestamp.from(c.madeAt()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    @Override
    public Optional<PayChange> findChange(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + CHG + " from workforce.pay_change where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcPayConfigRepository::change, t, id).stream().findFirst();
    }

    @Override
    public List<PayChange> changes(String t, String status, int limit) {
        return status == null ? jdbc.query("select " + CHG + " from workforce.pay_change where tenant_id = ? order by made_at desc, id desc limit ?", JdbcPayConfigRepository::change, t, limit)
                : jdbc.query("select " + CHG + " from workforce.pay_change where tenant_id = ? and status = ? order by made_at desc, id desc limit ?", JdbcPayConfigRepository::change, t, status, limit);
    }

    @Override
    public boolean decideChange(String t, String id, String status, String checker, Instant at, String note, String appliedRef) {
        return jdbc.update("update workforce.pay_change set status = ?, checker = ?, decided_at = ?, decision_note = ?, applied_ref = ? where tenant_id = ? and id = ? and status = 'draft'", status, checker, Timestamp.from(at), note, appliedRef, t, id) == 1;
    }

    @Override
    public boolean draftExists(String t, PayChange c) {
        try {
            return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from workforce.pay_change where tenant_id = ? and status = 'draft' and kind = ? and subject_key = ? and payload = ?::jsonb)", Boolean.class, t, c.kind(), c.subjectKey(), JSON.writeValueAsString(c.payload())));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    // ---- settings and link ------------------------------------------------------------------------------------------------------
    @Override
    public Optional<Settings> settings(String t) {
        return jdbc.query("select period_type, pay_day_of_month, default_payment_method, updated_at, updated_by, version from workforce.pay_period_settings where tenant_id = ?", (rs, i) -> {
            int day = rs.getInt("pay_day_of_month");
            return new Settings(rs.getString("period_type"), rs.wasNull() ? null : day, rs.getString("default_payment_method"), rs.getTimestamp("updated_at").toInstant(), rs.getString("updated_by"), rs.getLong("version"));
        }, t).stream().findFirst();
    }

    @Override
    public void saveSettings(String t, Settings s, boolean insert) {
        if (insert) jdbc.update("insert into workforce.pay_period_settings (tenant_id, period_type, pay_day_of_month, default_payment_method, updated_at, updated_by, version) values (?,?,?,?,?,?,1)",
                t, s.periodType(), s.payDayOfMonth(), s.defaultPaymentMethod(), Timestamp.from(s.updatedAt()), s.updatedBy());
        else jdbc.update("update workforce.pay_period_settings set period_type = ?, pay_day_of_month = ?, default_payment_method = ?, updated_at = ?, updated_by = ?, version = version + 1 where tenant_id = ?",
                s.periodType(), s.payDayOfMonth(), s.defaultPaymentMethod(), Timestamp.from(s.updatedAt()), s.updatedBy(), t);
    }

    @Override
    public Optional<String> employeeIdOfSubject(String t, String subject) {
        return jdbc.query("select employee_id from workforce.employee_login_link where tenant_id = ? and subject_id = ?", (rs, i) -> rs.getString(1), t, subject).stream().findFirst();
    }

    @Override
    public Optional<String> subjectOfEmployee(String t, String employeeId) {
        return jdbc.query("select subject_id from workforce.employee_login_link where tenant_id = ? and employee_id = ?", (rs, i) -> rs.getString(1), t, employeeId).stream().findFirst();
    }

    @Override
    public void saveLink(String t, String employeeId, String subjectId, Instant at, String by) {
        jdbc.update("insert into workforce.employee_login_link (tenant_id, employee_id, subject_id, linked_at, linked_by) values (?,?,?,?,?) "
                + "on conflict (tenant_id, employee_id) do update set subject_id = excluded.subject_id, linked_at = excluded.linked_at, linked_by = excluded.linked_by", t, employeeId, subjectId, Timestamp.from(at), by);
    }

    // ---- provenance -----------------------------------------------------------------------------------------------------------
    @Override
    public void insertSource(String t, PaySource s) {
        jdbc.update("insert into workforce.payslip_pay_source (tenant_id, payslip_id, pay_config_id, pay_config_version, pay_config_effective_from, grade_code, base_from_scale, statutory_set_id, other_allowances_xaf, bonus_xaf, "
                + "fixed_deductions_xaf, overtime_rate_per_hour_xaf, created_at) values (?,?,?,?,?,?,?,?,?,?,?,?,?)", t, s.payslipId(), s.payConfigId(), s.payConfigVersion(), d(s.payConfigEffectiveFrom()), s.gradeCode(), s.baseFromScale(),
                s.statutorySetId(), s.otherAllowancesXaf(), s.bonusXaf(), s.fixedDeductionsXaf(), s.overtimeRatePerHourXaf(), Timestamp.from(s.createdAt()));
    }

    @Override
    public Optional<PaySource> source(String t, String payslipId) {
        return jdbc.query("select payslip_id, pay_config_id, pay_config_version, pay_config_effective_from, grade_code, base_from_scale, statutory_set_id, other_allowances_xaf, bonus_xaf, fixed_deductions_xaf, "
                + "overtime_rate_per_hour_xaf, created_at, pay_config_approval_id from workforce.payslip_pay_source where tenant_id = ? and payslip_id = ?", (rs, i) -> new PaySource(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getDate(4).toLocalDate(), rs.getString(5),
                rs.getBoolean(6), rs.getLong(7), rs.getLong(8), rs.getLong(9), rs.getLong(10), rs.getLong(11), rs.getTimestamp(12).toInstant(), rs.getString(13)), t, payslipId).stream().findFirst();
    }
}
