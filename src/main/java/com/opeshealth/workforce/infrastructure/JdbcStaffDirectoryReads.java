package com.opeshealth.workforce.infrastructure;

import com.opeshealth.workforce.application.StaffDirectory;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/** Selects ONLY the display columns (full name, role label); tenant filtered explicitly and under RLS. */
public class JdbcStaffDirectoryReads implements StaffDirectory.Reads {
    private final JdbcTemplate jdbc;

    public JdbcStaffDirectoryReads(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<StaffDirectory.StaffDisplay> find(String t, String key) {
        return jdbc.query("select e.full_name, e.role from workforce.staff_employee e where e.tenant_id = ? and (e.id = ? or e.id = (select l.employee_id from workforce.employee_login_link l where l.tenant_id = ? and l.subject_id = ?)) limit 1",
                (rs, i) -> new StaffDirectory.StaffDisplay(rs.getString("full_name"), rs.getString("role")), t, key, t, key).stream().findFirst();
    }
}
