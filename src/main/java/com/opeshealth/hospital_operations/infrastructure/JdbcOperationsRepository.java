package com.opeshealth.hospital_operations.infrastructure;

import com.opeshealth.hospital_operations.application.OperationsRepository;
import com.opeshealth.hospital_operations.domain.Operations.*;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

public class JdbcOperationsRepository implements OperationsRepository {
    private final JdbcTemplate jdbc;

    public JdbcOperationsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    private <T> Page<T> page(StringBuilder sql, List<Object> args, String col, boolean desc, String cursor, int limit, RowMapper<T> m, Function<T, String> id, Function<T, Instant> at) {
        String cmp = desc ? "<" : ">";
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (").append(col).append(", id) ").append(cmp).append(" (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by ").append(col).append(desc ? " desc, id desc" : " asc, id asc").append(" limit ?");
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

    private static final String RES = "id, facility_id, name, category, description, status, location, created_by_actor, created_at, version";

    private static Resource resource(ResultSet rs, int n) throws SQLException {
        return new Resource(rs.getString("id"), rs.getString("facility_id"), rs.getString("name"), Category.fromDb(rs.getString("category")), rs.getString("description"), ResourceStatus.fromDb(rs.getString("status")),
                rs.getString("location"), rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public boolean resourceNameExists(String t, String facilityId, String name) {
        Integer n = jdbc.queryForObject("select count(*) from hospital_operations.resource where tenant_id = ? and coalesce(facility_id, '') = ? and lower(name) = lower(?)", Integer.class, t, facilityId == null ? "" : facilityId, name);
        return n != null && n > 0;
    }

    @Override
    public void insertResource(String t, Resource r) {
        jdbc.update("insert into hospital_operations.resource (tenant_id, id, facility_id, name, category, description, status, location, created_by_actor, created_at, version) values (?,?,?,?,?,?,?,?,?,?,?)",
                t, r.id(), r.facilityId(), r.name(), r.category().db(), r.description(), r.status().db(), r.location(), r.createdByActor(), ts(r.createdAt()), r.version());
    }

    @Override
    public Optional<Resource> findResource(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + RES + " from hospital_operations.resource where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcOperationsRepository::resource, t, id).stream().findFirst();
    }

    @Override
    public boolean saveResource(String t, Resource before, Resource a) {
        return jdbc.update("update hospital_operations.resource set description = ?, status = ?, location = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?", a.description(), a.status().db(), a.location(), t, a.id(), before.version()) > 0;
    }

    @Override
    public Page<Resource> resources(String t, Category category, ResourceStatus status, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + RES + " from hospital_operations.resource where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (category != null) { sql.append(" and category = ?"); args.add(category.db()); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, facilityScope);
        return page(sql, args, "created_at", true, cursor, limit, JdbcOperationsRepository::resource, Resource::id, Resource::createdAt);
    }

    private static final String BK = "id, facility_id, resource_id, purpose, patient_id, start_time, end_time, booked_by_actor, status, cancel_reason, created_at, version";

    private static Booking booking(ResultSet rs, int n) throws SQLException {
        return new Booking(rs.getString("id"), rs.getString("facility_id"), rs.getString("resource_id"), rs.getString("purpose"), rs.getString("patient_id"), rs.getTimestamp("start_time").toInstant(), rs.getTimestamp("end_time").toInstant(),
                rs.getString("booked_by_actor"), BookingStatus.fromDb(rs.getString("status")), rs.getString("cancel_reason"), rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public void insertBooking(String t, Booking b) {
        jdbc.update("insert into hospital_operations.booking (tenant_id, id, facility_id, resource_id, purpose, patient_id, start_time, end_time, booked_by_actor, status, cancel_reason, created_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, b.id(), b.facilityId(), b.resourceId(), b.purpose(), b.patientId(), ts(b.startTime()), ts(b.endTime()), b.bookedByActor(), b.status().db(), b.cancelReason(), ts(b.createdAt()), b.version());
    }

    @Override
    public Optional<Booking> findBooking(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + BK + " from hospital_operations.booking where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcOperationsRepository::booking, t, id).stream().findFirst();
    }

    @Override
    public boolean saveBooking(String t, Booking before, Booking a) {
        return jdbc.update("update hospital_operations.booking set status = ?, cancel_reason = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?", a.status().db(), a.cancelReason(), t, a.id(), before.version()) > 0;
    }

    @Override
    public List<Booking> overlapping(String t, String resourceId, Instant start, Instant end) {
        return jdbc.query("select " + BK + " from hospital_operations.booking where tenant_id = ? and resource_id = ? and status <> 'cancelled' and start_time < ? and ? < end_time order by start_time", JdbcOperationsRepository::booking,
                t, resourceId, ts(end), ts(start));
    }

    @Override
    public Page<Booking> bookings(String t, String resourceId, String patientId, BookingStatus status, Instant from, Instant to, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + BK + " from hospital_operations.booking where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (resourceId != null) { sql.append(" and resource_id = ?"); args.add(resourceId); }
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        if (from != null) { sql.append(" and end_time > ?"); args.add(ts(from)); }
        if (to != null) { sql.append(" and start_time < ?"); args.add(ts(to)); }
        scope(sql, args, facilityScope);
        return page(sql, args, "start_time", false, cursor, limit, JdbcOperationsRepository::booking, Booking::id, Booking::startTime);
    }
}
