package com.opeshealth.workforce.infrastructure;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.SelfServiceRepository;
import com.opeshealth.workforce.application.WorkforceRepository.Page;
import com.opeshealth.workforce.domain.SelfService.*;
import com.opeshealth.workforce.domain.Shifts.Shift;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcSelfServiceRepository implements SelfServiceRepository {
    private static final String SH = JdbcWorkforceRepository.SH;
    private static final String LIVE = " and status not in ('absent', 'reassigned')";
    private final JdbcTemplate jdbc;

    public JdbcSelfServiceRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }
    private static Integer intOrNull(ResultSet rs, String c) throws SQLException { int v = rs.getInt(c); return rs.wasNull() ? null : v; }
    private static String in(int n) { return String.join(",", Collections.nCopies(Math.max(1, n), "?")); }

    @Override
    public Set<String> selfIds(String t, String actor) {
        Set<String> ids = new LinkedHashSet<>();
        ids.add(actor);
        ids.addAll(jdbc.queryForList("select employee_id from workforce.employee_login_link where tenant_id = ? and subject_id = ?", String.class, t, actor));
        return ids;
    }

    @Override
    public String subjectFor(String t, String userId) {
        return jdbc.queryForList("select subject_id from workforce.employee_login_link where tenant_id = ? and employee_id = ?", String.class, t, userId).stream().findFirst().orElse(userId);
    }

    // ---- config ---------------------------------------------------------------------------------------------------------------
    @Override
    public Optional<Config> config(String t) {
        return jdbc.query("select clock_enabled, clock_in_opens_minutes, late_grace_minutes, early_leave_grace_minutes, reminder_lead_minutes, updated_by, updated_at, version from workforce.shift_self_service_config where tenant_id = ?",
                (rs, n) -> new Config(rs.getBoolean(1), intOrNull(rs, "clock_in_opens_minutes"), intOrNull(rs, "late_grace_minutes"), intOrNull(rs, "early_leave_grace_minutes"), intOrNull(rs, "reminder_lead_minutes"),
                        rs.getString(6), inst(rs.getTimestamp(7)), rs.getLong(8)), t).stream().findFirst();
    }

    @Override
    public boolean saveConfig(String t, Config c, long expected) {
        if (expected == 0)
            return jdbc.update("insert into workforce.shift_self_service_config (tenant_id, clock_enabled, clock_in_opens_minutes, late_grace_minutes, early_leave_grace_minutes, reminder_lead_minutes, updated_by, updated_at, version) "
                    + "values (?,?,?,?,?,?,?,?,1) on conflict (tenant_id) do nothing", t, c.clockEnabled(), c.clockInOpensMinutes(), c.lateGraceMinutes(), c.earlyLeaveGraceMinutes(), c.reminderLeadMinutes(), c.updatedBy(), ts(c.updatedAt())) > 0;
        return jdbc.update("update workforce.shift_self_service_config set clock_enabled = ?, clock_in_opens_minutes = ?, late_grace_minutes = ?, early_leave_grace_minutes = ?, reminder_lead_minutes = ?, updated_by = ?, updated_at = ?, "
                + "version = version + 1 where tenant_id = ? and version = ?", c.clockEnabled(), c.clockInOpensMinutes(), c.lateGraceMinutes(), c.earlyLeaveGraceMinutes(), c.reminderLeadMinutes(), c.updatedBy(), ts(c.updatedAt()), t, expected) > 0;
    }

    // ---- shifts ---------------------------------------------------------------------------------------------------------------
    @Override
    public Page<Shift> myShifts(String t, Set<String> ids, When when, Instant now, Instant from, Instant to, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + SH + " from workforce.shift where tenant_id = ? and user_id in (" + in(ids.size()) + ")");
        List<Object> args = new ArrayList<>(List.of(t));
        args.addAll(ids);
        boolean desc = when == When.PAST;
        switch (when) {
            case UPCOMING -> { sql.append(" and end_time > ?").append(LIVE); args.add(ts(now)); }
            case PAST -> { sql.append(" and end_time <= ?"); args.add(ts(now)); }
            case RANGE -> { sql.append(" and start_time < ? and end_time > ?").append(LIVE); args.add(ts(to)); args.add(ts(from)); }
        }
        if (cursor != null && !cursor.isBlank()) {
            String[] c;
            try { c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2); Instant.parse(c[0]); } catch (RuntimeException e) { throw new IllegalArgumentException("invalid cursor"); }
            sql.append(" and (start_time, id) ").append(desc ? "<" : ">").append(" (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0]))); args.add(c[1]);
        }
        sql.append(" order by start_time ").append(desc ? "desc" : "asc").append(", id ").append(desc ? "desc" : "asc").append(" limit ?");
        args.add(limit + 1);
        List<Shift> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcWorkforceRepository::shift, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Shift last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.startTime() + "|" + last.id()).getBytes());
        }
        return new Page<>(rows, next);
    }

    @Override
    public List<String> colleagues(String t, Shift s) {
        return jdbc.queryForList("select distinct user_name from workforce.shift where tenant_id = ? and id <> ? and user_id <> ? and coalesce(facility_id, '') = coalesce(?, '') and assigned_area = ?"
                + " and tstzrange(start_time, end_time) && tstzrange(?::timestamptz, ?::timestamptz)" + LIVE + " order by user_name limit 50", String.class,
                t, s.id(), s.userId(), s.facilityId(), s.assignedArea(), ts(s.startTime()), ts(s.endTime()));
    }

    @Override
    public List<Shift> shiftsOverlapping(String t, Set<String> ids, Instant from, Instant to) {
        List<Object> args = new ArrayList<>(List.of(t));
        args.addAll(ids);
        args.add(ts(to)); args.add(ts(from));
        return jdbc.query("select " + SH + " from workforce.shift where tenant_id = ? and user_id in (" + in(ids.size()) + ") and start_time < ? and end_time > ?" + LIVE + " order by start_time, id limit 500",
                JdbcWorkforceRepository::shift, args.toArray());
    }

    // ---- attendance -----------------------------------------------------------------------------------------------------------
    private static final String ATT = "shift_id, actor_id, clock_in_device_at, clock_in_server_at, clock_out_device_at, clock_out_server_at, version";

    private static Attendance att(ResultSet rs, int n) throws SQLException {
        return new Attendance(rs.getString(1), rs.getString(2), inst(rs.getTimestamp(3)), inst(rs.getTimestamp(4)), inst(rs.getTimestamp(5)), inst(rs.getTimestamp(6)), rs.getLong(7));
    }

    @Override
    public Optional<Attendance> attendance(String t, String shiftId) {
        return jdbc.query("select " + ATT + " from workforce.shift_attendance where tenant_id = ? and shift_id = ?", JdbcSelfServiceRepository::att, t, shiftId).stream().findFirst();
    }

    @Override
    public List<Attendance> attendances(String t, List<String> shiftIds) {
        if (shiftIds.isEmpty()) return List.of();
        List<Object> args = new ArrayList<>(List.of(t));
        args.addAll(shiftIds);
        return jdbc.query("select " + ATT + " from workforce.shift_attendance where tenant_id = ? and shift_id in (" + in(shiftIds.size()) + ")", JdbcSelfServiceRepository::att, args.toArray());
    }

    @Override
    public void insertAttendance(String t, Attendance a) {
        jdbc.update("insert into workforce.shift_attendance (tenant_id, shift_id, actor_id, clock_in_device_at, clock_in_server_at, version) values (?,?,?,?,?,1)", t, a.shiftId(), a.actorId(), ts(a.clockInDeviceAt()), ts(a.clockInServerAt()));
    }

    @Override
    public boolean clockOut(String t, String shiftId, Instant deviceAt, Instant serverAt, long expected) {
        return jdbc.update("update workforce.shift_attendance set clock_out_device_at = ?, clock_out_server_at = ?, version = version + 1 where tenant_id = ? and shift_id = ? and version = ? and clock_out_server_at is null",
                ts(deviceAt), ts(serverAt), t, shiftId, expected) > 0;
    }

    // ---- colleagues -----------------------------------------------------------------------------------------------------------
    @Override
    public List<Colleague> sameRoleColleagues(String t, Set<String> exclude, String role, String facilityId, Instant from, Instant to) {
        List<Object> args = new ArrayList<>(java.util.Arrays.asList(t, role, facilityId));
        args.addAll(exclude);
        List<String[]> users = jdbc.query("select user_id, (array_agg(user_name order by start_time desc))[1] from workforce.shift where tenant_id = ? and role = ? and coalesce(facility_id, '') = coalesce(?, '')"
                + " and user_id not in (" + in(exclude.size()) + ")" + LIVE + " group by user_id order by 2 limit 100", (rs, n) -> new String[] {rs.getString(1), rs.getString(2)}, args.toArray());
        Map<String, Colleague> out = new LinkedHashMap<>();
        for (String[] u : users) out.put(u[0], new Colleague(u[0], u[1], new ArrayList<>()));
        if (out.isEmpty()) return List.of();
        List<Object> a2 = new ArrayList<>(List.of(t, role, ts(from), ts(to)));
        a2.addAll(out.keySet());
        jdbc.query("select " + SH + " from workforce.shift where tenant_id = ? and role = ? and status = 'scheduled' and start_time >= ? and start_time < ? and user_id in (" + in(out.size()) + ") order by start_time, id limit 500",
                JdbcWorkforceRepository::shift, a2.toArray()).forEach(s -> out.get(s.userId()).shifts().add(s));
        return List.copyOf(out.values());
    }

    @Override
    public Optional<String> nameOfRosterUserWithRole(String t, String userId, String role) {
        return jdbc.queryForList("select user_name from workforce.shift where tenant_id = ? and user_id = ? and role = ?" + LIVE + " order by start_time desc limit 1", String.class, t, userId, role).stream().findFirst();
    }

    @Override
    public Optional<String> rosterName(String t, Set<String> ids) {
        List<Object> args = new ArrayList<>(List.of(t));
        args.addAll(ids);
        return jdbc.queryForList("select user_name from workforce.shift where tenant_id = ? and user_id in (" + in(ids.size()) + ") order by start_time desc limit 1", String.class, args.toArray()).stream().findFirst();
    }

    @Override
    public Optional<String> rosterFacility(String t, Set<String> ids) {
        List<Object> args = new ArrayList<>(List.of(t));
        args.addAll(ids);
        return jdbc.queryForList("select facility_id from workforce.shift where tenant_id = ? and user_id in (" + in(ids.size()) + ") order by start_time desc limit 1", String.class, args.toArray()).stream()
                .filter(java.util.Objects::nonNull).findFirst();
    }

    /** Organisation-wide rows (facility_id null) plus the scope's facilities; '*' or a null scope adds no filter. */
    private static void facilityScope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope == null || scope.contains(TenantContext.ALL_FACILITIES)) return;
        sql.append(" and (facility_id is null").append(scope.isEmpty() ? ")" : " or facility_id in (" + in(scope.size()) + "))");
        args.addAll(scope);
    }

    // ---- swaps ----------------------------------------------------------------------------------------------------------------
    private static final String SW = "id, facility_id, kind, requester_shift_id, requester_user_id, requested_by_actor, requester_name, target_user_id, target_user_name, target_shift_id, reason, status, "
            + "responded_by_actor, responded_at, decided_by_actor, decided_at, decision_note, created_at, version";

    private static SwapRequest swap(ResultSet rs, int n) throws SQLException {
        return new SwapRequest(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11),
                rs.getString(12), rs.getString(13), inst(rs.getTimestamp(14)), rs.getString(15), inst(rs.getTimestamp(16)), rs.getString(17), inst(rs.getTimestamp(18)), rs.getLong(19));
    }

    @Override
    public void insertSwap(String t, SwapRequest r) {
        jdbc.update("insert into workforce.shift_swap_request (tenant_id, " + SW + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, r.id(), r.facilityId(), r.kind(), r.requesterShiftId(), r.requesterUserId(),
                r.requestedByActor(), r.requesterName(), r.targetUserId(), r.targetUserName(), r.targetShiftId(), r.reason(), r.status(), r.respondedByActor(), ts(r.respondedAt()), r.decidedByActor(), ts(r.decidedAt()),
                r.decisionNote(), ts(r.createdAt()), r.version());
    }

    @Override
    public Optional<SwapRequest> findSwap(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + SW + " from workforce.shift_swap_request where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcSelfServiceRepository::swap, t, id).stream().findFirst();
    }

    @Override
    public boolean saveSwap(String t, SwapRequest b, SwapRequest a) {
        return jdbc.update("update workforce.shift_swap_request set status = ?, responded_by_actor = ?, responded_at = ?, decided_by_actor = ?, decided_at = ?, decision_note = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.status(), a.respondedByActor(), ts(a.respondedAt()), a.decidedByActor(), ts(a.decidedAt()), a.decisionNote(), t, a.id(), b.version()) > 0;
    }

    @Override
    public Page<SwapRequest> swaps(String t, String box, Set<String> ids, String status, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + SW + " from workforce.shift_swap_request where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (!box.equals("all")) { sql.append(box.equals("mine") ? " and requester_user_id in (" : " and target_user_id in (").append(in(ids.size())).append(")"); args.addAll(ids); }
        else facilityScope(sql, args, scope);
        if (status != null) { sql.append(" and status = ?"); args.add(status); }
        return pageDesc(sql, args, cursor, limit, JdbcSelfServiceRepository::swap, SwapRequest::id, SwapRequest::createdAt);
    }

    private <T> Page<T> pageDesc(StringBuilder sql, List<Object> args, String cursor, int limit, org.springframework.jdbc.core.RowMapper<T> m, java.util.function.Function<T, String> id, java.util.function.Function<T, Instant> at) {
        if (cursor != null && !cursor.isBlank()) {
            String[] c;
            try { c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2); Instant.parse(c[0]); } catch (RuntimeException e) { throw new IllegalArgumentException("invalid cursor"); }
            sql.append(" and (created_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0]))); args.add(c[1]);
        }
        sql.append(" order by created_at desc, id desc limit ?");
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

    // ---- time off -------------------------------------------------------------------------------------------------------------
    private static final String TO = "id, facility_id, requested_by_actor, requester_name, start_date, end_date, reason, status, decided_by_actor, decided_at, decision_note, created_at, version";

    private static TimeOff timeOff(ResultSet rs, int n) throws SQLException {
        return new TimeOff(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getDate(5).toLocalDate(), rs.getDate(6).toLocalDate(), rs.getString(7), rs.getString(8), rs.getString(9), inst(rs.getTimestamp(10)),
                rs.getString(11), inst(rs.getTimestamp(12)), rs.getLong(13));
    }

    @Override
    public void insertTimeOff(String t, TimeOff x) {
        jdbc.update("insert into workforce.time_off_request (tenant_id, " + TO + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, x.id(), x.facilityId(), x.requestedByActor(), x.requesterName(), java.sql.Date.valueOf(x.startDate()),
                java.sql.Date.valueOf(x.endDate()), x.reason(), x.status(), x.decidedByActor(), ts(x.decidedAt()), x.decisionNote(), ts(x.createdAt()), x.version());
    }

    @Override
    public Optional<TimeOff> findTimeOff(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + TO + " from workforce.time_off_request where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcSelfServiceRepository::timeOff, t, id).stream().findFirst();
    }

    @Override
    public boolean saveTimeOff(String t, TimeOff b, TimeOff a) {
        return jdbc.update("update workforce.time_off_request set status = ?, decided_by_actor = ?, decided_at = ?, decision_note = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.status(), a.decidedByActor(), ts(a.decidedAt()), a.decisionNote(), t, a.id(), b.version()) > 0;
    }

    @Override
    public Page<TimeOff> timeOff(String t, String actor, String status, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + TO + " from workforce.time_off_request where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (actor != null) { sql.append(" and requested_by_actor = ?"); args.add(actor); }
        facilityScope(sql, args, scope);
        if (status != null) { sql.append(" and status = ?"); args.add(status); }
        return pageDesc(sql, args, cursor, limit, JdbcSelfServiceRepository::timeOff, TimeOff::id, TimeOff::createdAt);
    }

    // ---- unavailability -------------------------------------------------------------------------------------------------------
    private static final String UN = "id, facility_id, actor_id, actor_name, day, note, status, created_at, withdrawn_at, version";

    private static Unavailability un(ResultSet rs, int n) throws SQLException {
        return new Unavailability(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getDate(5).toLocalDate(), rs.getString(6), rs.getString(7), inst(rs.getTimestamp(8)), inst(rs.getTimestamp(9)), rs.getLong(10));
    }

    @Override
    public void insertUnavailability(String t, Unavailability u) {
        jdbc.update("insert into workforce.staff_unavailability (tenant_id, " + UN + ") values (?,?,?,?,?,?,?,?,?,?,?)", t, u.id(), u.facilityId(), u.actorId(), u.actorName(), java.sql.Date.valueOf(u.day()), u.note(), u.status(),
                ts(u.createdAt()), ts(u.withdrawnAt()), u.version());
    }

    @Override
    public Optional<Unavailability> findUnavailability(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + UN + " from workforce.staff_unavailability where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcSelfServiceRepository::un, t, id).stream().findFirst();
    }

    @Override
    public boolean withdrawUnavailability(String t, String id, Instant at, long expected) {
        return jdbc.update("update workforce.staff_unavailability set status = 'withdrawn', withdrawn_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and status = 'active'", ts(at), t, id, expected) > 0;
    }

    @Override
    public boolean activeUnavailabilityExists(String t, String actor, LocalDate day) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from workforce.staff_unavailability where tenant_id = ? and actor_id = ? and day = ? and status = 'active')", Boolean.class, t, actor, java.sql.Date.valueOf(day)));
    }

    @Override
    public List<Unavailability> unavailability(String t, String actor, Set<String> scope, LocalDate from, LocalDate to) {
        StringBuilder sql = new StringBuilder("select " + UN + " from workforce.staff_unavailability where tenant_id = ? and status = 'active' and day between ? and ?");
        List<Object> args = new ArrayList<>(List.of(t, java.sql.Date.valueOf(from), java.sql.Date.valueOf(to)));
        if (actor != null) { sql.append(" and actor_id = ?"); args.add(actor); }
        facilityScope(sql, args, scope);
        sql.append(" order by day, id limit 1000");
        return jdbc.query(sql.toString(), JdbcSelfServiceRepository::un, args.toArray());
    }
}
