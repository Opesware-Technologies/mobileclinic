package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.UserMembershipRepository;
import java.sql.Array;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JdbcTemplate adapter; every call runs inside a tenant-bound transaction, RLS does the isolation. */
public class JdbcUserMembershipRepository implements UserMembershipRepository {
    private static final String COLS = "subject_id, display_name, status, facility_ids, version, created_at, created_by, updated_at, updated_by";
    private final JdbcTemplate jdbc;

    public JdbcUserMembershipRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static final RowMapper<Membership> MAP = (rs, i) -> new Membership(rs.getString(1), rs.getString(2), rs.getString(3), facilities(rs.getArray(4)), rs.getLong(5),
            rs.getTimestamp(6).toInstant(), rs.getString(7), rs.getTimestamp(8).toInstant(), rs.getString(9));

    private static List<String> facilities(Array a) throws SQLException { return a == null ? List.of() : List.of((String[]) a.getArray()); }

    @Override
    public boolean insert(String tenantId, Membership m) {
        try {
            jdbc.update("insert into platform.user_memberships (tenant_id, " + COLS + ") values (?,?,?,?,?::text[],?,?,?,?,?)", tenantId, m.subjectId(), m.displayName(), m.status(),
                    toArray(m.facilityIds()), m.version(), Timestamp.from(m.createdAt()), m.createdBy(), Timestamp.from(m.updatedAt()), m.updatedBy());
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    @Override
    public Optional<Membership> find(String subjectId, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from platform.user_memberships where subject_id = ?" + (forUpdate ? " for update" : ""), MAP, subjectId).stream().findFirst();
    }

    @Override
    public List<Membership> list(int limit) { return jdbc.query("select " + COLS + " from platform.user_memberships order by subject_id limit ?", MAP, limit); }

    @Override
    public long countActive() {
        Long n = jdbc.queryForObject("select count(*) from platform.user_memberships where tenant_id = platform.current_tenant_id() and status = 'active'", Long.class);
        return n == null ? 0 : n;
    }

    @Override
    public boolean update(Membership before, String displayName, String status, List<String> facilityIds, Instant now, String by) {
        return jdbc.update("update platform.user_memberships set display_name = ?, status = ?, facility_ids = ?::text[], version = version + 1, updated_at = ?, updated_by = ? where subject_id = ? and version = ?",
                displayName, status, toArray(facilityIds), Timestamp.from(now), by, before.subjectId(), before.version()) > 0;
    }

    @Override
    public void insertEvent(String tenantId, Event e) {
        jdbc.update("insert into platform.user_membership_events (event_id, tenant_id, subject_id, action, detail, actor_id, reason, occurred_at) values (?::uuid,?,?,?,?,?,?,?)",
                e.eventId(), tenantId, e.subjectId(), e.action(), e.detail(), e.actorId(), e.reason(), Timestamp.from(e.occurredAt()));
    }

    @Override
    public List<Event> history(String subjectId, int limit) {
        return jdbc.query("select event_id, subject_id, action, detail, actor_id, reason, occurred_at from platform.user_membership_events where subject_id = ? order by seq desc limit ?",
                (rs, i) -> new Event(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant()), subjectId, limit);
    }

    @Override
    public java.util.Set<String> existingFacilities(List<String> ids) {
        if (ids.isEmpty()) return java.util.Set.of();
        return new java.util.HashSet<>(jdbc.queryForList(
                "select facility_id from platform.facilities where tenant_id = platform.current_tenant_id() and facility_id = any(?::text[])", String.class, toArray(ids)));
    }

    @Override
    public java.util.Optional<String> facilityDisplayName(List<String> ids) {
        List<String> real = ids.stream().filter(f -> !"*".equals(f)).toList();
        List<String> names = real.isEmpty()
                ? jdbc.queryForList("select display_name from platform.facilities where tenant_id = platform.current_tenant_id() order by created_at, facility_id limit 1", String.class)
                : jdbc.queryForList("select display_name from platform.facilities where tenant_id = platform.current_tenant_id() and facility_id = ?", String.class, real.get(0));
        return names.stream().findFirst();
    }

    private static String toArray(List<String> l) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < l.size(); i++) sb.append(i == 0 ? "" : ",").append('"').append(l.get(i).replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
        return sb.append('}').toString();
    }
}
