package com.opeshealth.workforce.infrastructure;

import com.opeshealth.workforce.application.StaffIdDirectory;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Pre-authentication lookup: binds the transaction-local {@code app.staff_id_lookup} setting that the staff_id_auth_lookup policies (V60580) match, and nothing else. */
public class JdbcStaffIdDirectory implements StaffIdDirectory {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public JdbcStaffIdDirectory(JdbcTemplate jdbc, PlatformTransactionManager tm) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(tm);
        this.tx.setReadOnly(true);
    }

    @Override
    public Optional<StaffLogin> resolve(String raw) {
        String staffId = StaffIdDirectory.normalise(raw);
        if (staffId == null) return Optional.empty();
        List<StaffLogin> rows = tx.execute(s -> {
            jdbc.queryForObject("select set_config('app.staff_id_lookup', ?, true)", String.class, staffId);
            return jdbc.query("select e.tenant_id, e.staff_id, l.subject_id from workforce.staff_employee e join workforce.employee_login_link l on l.tenant_id = e.tenant_id and l.employee_id = e.id "
                    + "where e.staff_id = ? and e.status <> 'offboarded' limit 2", (rs, i) -> new StaffLogin(rs.getString(1), rs.getString(2), rs.getString(3)), staffId);
        });
        return rows == null || rows.size() != 1 ? Optional.empty() : Optional.of(rows.get(0));
    }
}
