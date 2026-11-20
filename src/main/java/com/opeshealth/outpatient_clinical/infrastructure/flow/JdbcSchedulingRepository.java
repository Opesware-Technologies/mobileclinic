package com.opeshealth.outpatient_clinical.infrastructure.flow;

import static com.opeshealth.outpatient_clinical.infrastructure.flow.JdbcSupport.*;

import com.opeshealth.outpatient_clinical.application.flow.SchedulingRepository;
import com.opeshealth.outpatient_clinical.domain.flow.Appointment;
import com.opeshealth.outpatient_clinical.domain.flow.Appointment.*;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.VisitType;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.WaitlistEntry;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcSchedulingRepository implements SchedulingRepository {
    private static final String A = "id, facility_id, patient_id, visit_type_code, provider_id, room_id, starts_at, ends_at, status, channel, series_id, rescheduled_to, status_reason, created_by, created_at, updated_at, version";
    private static final String W = "id, facility_id, patient_id, visit_type_code, provider_id, earliest_at, latest_at, status, appointment_id, created_by, created_at, updated_at, version";
    private static final String V = "code, name_en, name_fr, colour, default_minutes, active, created_by, created_at, updated_at, version";
    private final JdbcTemplate jdbc;
    public JdbcSchedulingRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Appointment mapA(ResultSet rs, int n) throws SQLException {
        return new Appointment(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("visit_type_code"), rs.getString("provider_id"), rs.getString("room_id"),
                inst(rs, "starts_at"), inst(rs, "ends_at"), Status.fromDb(rs.getString("status")), Channel.fromDb(rs.getString("channel")), rs.getString("series_id"), rs.getString("rescheduled_to"),
                rs.getString("status_reason"), rs.getString("created_by"), inst(rs, "created_at"), inst(rs, "updated_at"), rs.getLong("version"));
    }
    private static WaitlistEntry mapW(ResultSet rs, int n) throws SQLException {
        return new WaitlistEntry(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("visit_type_code"), rs.getString("provider_id"), inst(rs, "earliest_at"), inst(rs, "latest_at"),
                WaitlistEntry.Status.fromDb(rs.getString("status")), rs.getString("appointment_id"), rs.getString("created_by"), inst(rs, "created_at"), inst(rs, "updated_at"), rs.getLong("version"));
    }
    private static VisitType mapV(ResultSet rs, int n) throws SQLException {
        int dm = rs.getInt("default_minutes");
        Integer dmv = rs.wasNull() ? null : dm;
        return new VisitType(rs.getString("code"), rs.getString("name_en"), rs.getString("name_fr"), rs.getString("colour"), dmv, rs.getBoolean("active"),
                rs.getString("created_by"), inst(rs, "created_at"), inst(rs, "updated_at"), rs.getLong("version"));
    }

    @Override public Optional<VisitType> findVisitType(String t, String code) { return jdbc.query("select " + V + " from outpatient_clinical.visit_type where tenant_id = ? and code = ?", JdbcSchedulingRepository::mapV, t, code).stream().findFirst(); }
    @Override public List<VisitType> visitTypes(String t) { return jdbc.query("select " + V + " from outpatient_clinical.visit_type where tenant_id = ? order by code", JdbcSchedulingRepository::mapV, t); }
    @Override public void insertVisitType(String t, VisitType v) {
        jdbc.update("insert into outpatient_clinical.visit_type (tenant_id, " + V + ") values (?,?,?,?,?,?,?,?,?,?,?)", t, v.code(), v.nameEn(), v.nameFr(), v.colour(), v.defaultMinutes(), v.active(), v.createdBy(), ts(v.createdAt()), ts(v.updatedAt()), v.version());
    }
    @Override public boolean updateVisitType(String t, VisitType v, long expected) {
        return jdbc.update("update outpatient_clinical.visit_type set name_en = ?, name_fr = ?, colour = ?, default_minutes = ?, active = ?, updated_at = ?, version = ? where tenant_id = ? and code = ? and version = ?",
                v.nameEn(), v.nameFr(), v.colour(), v.defaultMinutes(), v.active(), ts(v.updatedAt()), v.version(), t, v.code(), expected) == 1;
    }
    @Override public void lock(String t, String kind, String id) { jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t + "|" + kind + "|" + id); }
    @Override public int countOverlapping(String t, String kind, String id, Instant start, Instant end, String exclude) {
        String col = kind.equals("room") ? "room_id" : "provider_id";
        Integer n = jdbc.queryForObject("select count(*) from outpatient_clinical.appointment where tenant_id = ? and " + col + " = ? and status in ('requested','confirmed','checked_in') and starts_at < ? and ends_at > ? and id <> ?",
                Integer.class, t, id, ts(end), ts(start), exclude);
        return n == null ? 0 : n;
    }
    @Override public void insert(String t, Appointment a) {
        jdbc.update("insert into outpatient_clinical.appointment (tenant_id, " + A + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, a.id(), a.facilityId(), a.patientId(), a.visitTypeCode(), a.providerId(), a.roomId(),
                ts(a.startsAt()), ts(a.endsAt()), a.status().db(), a.channel().db(), a.seriesId(), a.rescheduledTo(), a.statusReason(), a.createdBy(), ts(a.createdAt()), ts(a.updatedAt()), a.version());
    }
    @Override public Optional<Appointment> find(String t, String id) { return jdbc.query("select " + A + " from outpatient_clinical.appointment where tenant_id = ? and id = ?", JdbcSchedulingRepository::mapA, t, id).stream().findFirst(); }
    @Override public boolean update(String t, Appointment a, long expected) {
        return jdbc.update("update outpatient_clinical.appointment set status = ?, status_reason = ?, rescheduled_to = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                a.status().db(), a.statusReason(), a.rescheduledTo(), ts(a.updatedAt()), a.version(), t, a.id(), expected) == 1;
    }
    @Override public List<Appointment> bySeries(String t, String sid) { return jdbc.query("select " + A + " from outpatient_clinical.appointment where tenant_id = ? and series_id = ? order by starts_at, id", JdbcSchedulingRepository::mapA, t, sid); }
    @Override public Page<Appointment> page(String t, Filter f, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + A + " from outpatient_clinical.appointment where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (f.patientId() != null) { sql.append(" and patient_id = ?"); args.add(f.patientId()); }
        if (f.providerId() != null) { sql.append(" and provider_id = ?"); args.add(f.providerId()); }
        if (f.roomId() != null) { sql.append(" and room_id = ?"); args.add(f.roomId()); }
        if (f.facilityId() != null) { sql.append(" and facility_id = ?"); args.add(f.facilityId()); }
        if (f.status() != null) { sql.append(" and status = ?"); args.add(f.status().db()); }
        if (f.from() != null) { sql.append(" and starts_at >= ?"); args.add(ts(f.from())); }
        if (f.to() != null) { sql.append(" and starts_at < ?"); args.add(ts(f.to())); }
        scope(sql, args, scope, "facility_id");
        after(sql, args, cursor, "starts_at", true);
        sql.append(" order by starts_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Appointment> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcSchedulingRepository::mapA, args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); Appointment l = rows.get(rows.size() - 1); next = cursor(l.startsAt(), l.id()); }
        return new Page<>(rows, next);
    }
    @Override public void insertWaitlist(String t, WaitlistEntry w) {
        jdbc.update("insert into outpatient_clinical.appointment_waitlist (tenant_id, " + W + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, w.id(), w.facilityId(), w.patientId(), w.visitTypeCode(), w.providerId(), ts(w.earliestAt()), ts(w.latestAt()),
                w.status().db(), w.appointmentId(), w.createdBy(), ts(w.createdAt()), ts(w.updatedAt()), w.version());
    }
    @Override public Optional<WaitlistEntry> findWaitlist(String t, String id) { return jdbc.query("select " + W + " from outpatient_clinical.appointment_waitlist where tenant_id = ? and id = ?", JdbcSchedulingRepository::mapW, t, id).stream().findFirst(); }
    @Override public boolean updateWaitlist(String t, WaitlistEntry w, long expected) {
        return jdbc.update("update outpatient_clinical.appointment_waitlist set status = ?, appointment_id = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                w.status().db(), w.appointmentId(), ts(w.updatedAt()), w.version(), t, w.id(), expected) == 1;
    }
    @Override public Page<WaitlistEntry> waitlist(String t, WaitlistEntry.Status status, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + W + " from outpatient_clinical.appointment_waitlist where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, scope, "facility_id");
        after(sql, args, cursor, "created_at", false);
        sql.append(" order by created_at, id limit ?");
        args.add(limit + 1);
        List<WaitlistEntry> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcSchedulingRepository::mapW, args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); WaitlistEntry l = rows.get(rows.size() - 1); next = cursor(l.createdAt(), l.id()); }
        return new Page<>(rows, next);
    }

    @Override
    public boolean patientSeenAt(String t, String patientId, String facilityId) {
        Boolean b = jdbc.queryForObject("select exists (select 1 from outpatient_clinical.appointment where tenant_id = ? and patient_id = ? and facility_id = ? and status = 'checked_in')"
                + " or exists (select 1 from outpatient_clinical.encounter where tenant_id = ? and patient_id = ? and facility_id = ?)", Boolean.class, t, patientId, facilityId, t, patientId, facilityId);
        return Boolean.TRUE.equals(b);
    }
}
