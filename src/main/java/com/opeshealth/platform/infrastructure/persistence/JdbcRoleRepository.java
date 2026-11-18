package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.RoleRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** JdbcTemplate adapter; every call runs inside a tenant-bound transaction, RLS does the isolation. */
public class JdbcRoleRepository implements RoleRepository {
    private final JdbcTemplate jdbc;

    public JdbcRoleRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public int roleCount(String tenantId) { return jdbc.queryForObject("select count(*) from platform.roles where tenant_id = ?", Integer.class, tenantId); }

    @Override
    public void insertRole(String tenantId, RoleRow r, Instant now) {
        jdbc.update("insert into platform.roles (tenant_id, role_key, name, badge, description, sort_order, created_at) values (?,?,?,?,?,?,?) on conflict do nothing",
                tenantId, r.roleKey(), r.name(), r.badge(), r.description(), r.sortOrder(), Timestamp.from(now));
    }

    @Override
    public void insertRolePermission(String tenantId, String roleKey, String code, boolean allowed, Instant now, String by) {
        jdbc.update("insert into platform.role_permissions (tenant_id, role_key, permission_code, allowed, updated_at, updated_by) values (?,?,?,?,?,?) on conflict do nothing",
                tenantId, roleKey, code, allowed, Timestamp.from(now), by);
    }

    @Override
    public List<RoleRow> roles() {
        return jdbc.query("select role_key, name, badge, description, sort_order from platform.roles order by sort_order, role_key",
                (rs, i) -> new RoleRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5)));
    }

    @Override
    public Map<String, Map<String, Boolean>> permissionMatrix() {
        Map<String, Map<String, Boolean>> m = new LinkedHashMap<>();
        jdbc.query("select role_key, permission_code, allowed from platform.role_permissions order by role_key, permission_code",
                rs -> { m.computeIfAbsent(rs.getString(1), k -> new LinkedHashMap<>()).put(rs.getString(2), rs.getBoolean(3)); });
        return m;
    }

    @Override
    public void lockRolePermissions(String roleKey) {
        jdbc.query("select 1 from platform.role_permissions where role_key = ? order by permission_code for update", rs -> { }, roleKey);
    }

    @Override
    public boolean setPermission(String roleKey, String code, boolean allowed, Instant now, String by) {
        return jdbc.update("update platform.role_permissions set allowed = ?, updated_at = ?, updated_by = ? where role_key = ? and permission_code = ? and allowed <> ?",
                allowed, Timestamp.from(now), by, roleKey, code, allowed) > 0;
    }

    @Override
    public void insertPermissionEvent(String tenantId, PermissionEvent e) {
        jdbc.update("insert into platform.role_permission_events (event_id, tenant_id, role_key, permission_code, allowed, actor_id, reason, occurred_at) values (?::uuid,?,?,?,?,?,?,?)",
                e.eventId(), tenantId, e.roleKey(), e.permissionCode(), e.allowed(), e.actorId(), e.reason(), Timestamp.from(e.occurredAt()));
    }

    @Override
    public void insertAssignmentEvent(String tenantId, AssignmentEvent e) {
        jdbc.update("insert into platform.role_assignment_events (event_id, tenant_id, subject_id, role_key, action, actor_id, reason, occurred_at) values (?::uuid,?,?,?,?,?,?,?)",
                e.eventId(), tenantId, e.subjectId(), e.roleKey(), e.action(), e.actorId(), e.reason(), Timestamp.from(e.occurredAt()));
    }

    @Override
    public Set<String> activeRolesOf(String subjectId) {
        return new LinkedHashSet<>(jdbc.queryForList(
                "select role_key from (select distinct on (role_key) role_key, action from platform.role_assignment_events where subject_id = ? order by role_key, seq desc) t "
                        + "where action = 'grant' order by role_key", String.class, subjectId));
    }

    @Override
    public List<AssignmentEvent> assignmentHistory(String subjectId, String roleKey, int limit) {
        return jdbc.query("select event_id, subject_id, role_key, action, actor_id, reason, occurred_at from platform.role_assignment_events "
                        + "where (?::text is null or subject_id = ?) and (?::text is null or role_key = ?) order by seq desc limit ?",
                (rs, i) -> new AssignmentEvent(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant()),
                subjectId, subjectId, roleKey, roleKey, limit);
    }

    @Override
    public List<PermissionEvent> permissionHistory(String roleKey, int limit) {
        return jdbc.query("select event_id, role_key, permission_code, allowed, actor_id, reason, occurred_at from platform.role_permission_events "
                        + "where (?::text is null or role_key = ?) order by seq desc limit ?",
                (rs, i) -> new PermissionEvent(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant()),
                roleKey, roleKey, limit);
    }
}
