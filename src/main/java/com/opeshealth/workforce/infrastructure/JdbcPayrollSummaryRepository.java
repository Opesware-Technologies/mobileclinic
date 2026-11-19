package com.opeshealth.workforce.infrastructure;

import com.opeshealth.workforce.application.PayrollSummaryService.Repository;
import com.opeshealth.workforce.application.PayrollSummaryService.Row;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** Tenant-first aggregate over workforce.payslip (RLS forced as well). */
public class JdbcPayrollSummaryRepository implements Repository {
    private final JdbcTemplate jdbc;

    public JdbcPayrollSummaryRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public List<Row> summary(String tenant, Set<String> facilities, String fromMonth, String toMonth, boolean byCostCentre) {
        List<Object> a = new ArrayList<>(List.of(tenant, fromMonth, toMonth));
        StringBuilder sql = new StringBuilder("SELECT p.period_month, p.status, " + (byCostCentre ? "p.department" : "NULL::varchar") + ", count(*), sum(p.gross_salary_xaf), sum(p.total_employee_deductions_xaf), sum(p.total_employer_cnps_xaf), sum(p.net_payable_xaf), "
                + "count(*) FILTER (WHERE p.dipe_declared) FROM workforce.payslip p JOIN workforce.staff_employee e ON e.tenant_id = p.tenant_id AND e.id = p.employee_id WHERE p.tenant_id = ? AND p.period_month BETWEEN ? AND ?");
        if (facilities != null) {
            sql.append(" AND (e.facility_id IS NULL");
            for (String f : facilities) { sql.append(" OR e.facility_id = ?"); a.add(f); }
            sql.append(")");
        }
        sql.append(" GROUP BY 1, 2, 3 ORDER BY 1, 2, 3");
        return jdbc.query(sql.toString(), (rs, n) -> new Row(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getLong(5), rs.getLong(6), rs.getLong(7), rs.getLong(8), rs.getInt(9)), a.toArray());
    }
}
