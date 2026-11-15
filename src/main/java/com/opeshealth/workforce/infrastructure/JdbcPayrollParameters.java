package com.opeshealth.workforce.infrastructure;

import com.opeshealth.workforce.application.PayrollParameterJson;
import com.opeshealth.workforce.application.PayrollParameters;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.domain.CameroonPayroll.Params;
import java.sql.Date;
import java.time.YearMonth;
import org.springframework.jdbc.core.JdbcTemplate;

/** Reads the parameter set in force through platform.statutory_params_effective (SECURITY DEFINER, global law data, read-only for the application role). */
public class JdbcPayrollParameters implements PayrollParameters {
    public static final String CODE = "cm_payroll";
    private final JdbcTemplate jdbc;

    public JdbcPayrollParameters(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Params effectiveFor(YearMonth period) {
        var rows = jdbc.query("select set_id, params from platform.statutory_params_effective(?, ?)", (rs, i) -> new Object[] {rs.getLong(1), rs.getString(2)}, CODE, Date.valueOf(period.atDay(1)));
        if (rows.isEmpty()) throw new WorkforceException(WorkforceException.Kind.INVALID, "no statutory payroll parameters are in force for " + period);
        try {
            return PayrollParameterJson.parse((Long) rows.get(0)[0], (String) rows.get(0)[1]);
        } catch (RuntimeException e) {
            throw new WorkforceException(WorkforceException.Kind.INVALID, "the statutory payroll parameter set in force is malformed: " + e.getMessage());
        }
    }
}
