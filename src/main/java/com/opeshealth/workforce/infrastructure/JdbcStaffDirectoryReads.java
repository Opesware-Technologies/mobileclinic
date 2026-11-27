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

    @Override
    public java.util.List<StaffDirectory.Messageable> searchMessageable(String t, String text, String department, String title, java.util.Set<String> scope, boolean all, int limit) {
        return messageable(t, null, text, department, title, scope, all, limit, null);
    }

    @Override
    public Optional<StaffDirectory.Messageable> findMessageable(String t, String subject, java.util.Set<String> scope, boolean all) {
        return messageable(t, subject, null, null, null, scope, all, 1, null).stream().findFirst();
    }

    @Override
    public Optional<StaffDirectory.Messageable> findMessageableInRoles(String t, String subject, java.util.Set<String> scope, boolean all, java.util.Set<String> roleCodes) {
        if (roleCodes == null || roleCodes.isEmpty()) return Optional.empty();
        return messageable(t, subject, null, null, null, scope, all, 1, roleCodes).stream().findFirst();
    }

    private java.util.List<StaffDirectory.Messageable> messageable(String t, String subject, String text, String department, String title, java.util.Set<String> scope, boolean all, int limit, java.util.Set<String> roleCodes) {
        StringBuilder sql = new StringBuilder("select l.subject_id, e.full_name, e.role, e.department, e.employee_number, e.facility_id from workforce.staff_employee e"
                + " join workforce.employee_login_link l on l.tenant_id = e.tenant_id and l.employee_id = e.id where e.tenant_id = ? and e.status in ('active', 'onboarding', 'appraisal')");
        java.util.List<Object> args = new java.util.ArrayList<>(java.util.List.of(t));
        if (subject != null) { sql.append(" and l.subject_id = ?"); args.add(subject); }
        if (text != null) {
            String like = "%" + text.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            sql.append(" and (lower(e.full_name) like ? or lower(e.employee_number) like ?)"); args.add(like); args.add(like);
        }
        if (department != null) { sql.append(" and e.department = ?"); args.add(department); }
        if (title != null) { sql.append(" and e.role = ?"); args.add(title); }
        if (roleCodes != null) { sql.append(" and e.staff_role_code in (").append(String.join(",", java.util.Collections.nCopies(roleCodes.size(), "?"))).append(")"); args.addAll(roleCodes); }
        if (!all) {
            if (scope.isEmpty()) sql.append(" and e.facility_id is null");
            else { sql.append(" and (e.facility_id is null or e.facility_id in (").append(String.join(",", java.util.Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
        }
        sql.append(" order by e.full_name, e.id limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), (rs, i) -> new StaffDirectory.Messageable(rs.getString("subject_id"), rs.getString("full_name"), rs.getString("role"), rs.getString("department"),
                rs.getString("employee_number"), rs.getString("facility_id")), args.toArray());
    }
}
