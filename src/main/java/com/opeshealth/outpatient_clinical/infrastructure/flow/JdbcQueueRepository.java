package com.opeshealth.outpatient_clinical.infrastructure.flow;

import static com.opeshealth.outpatient_clinical.infrastructure.flow.JdbcSupport.*;

import com.opeshealth.outpatient_clinical.application.flow.QueueRepository;
import com.opeshealth.outpatient_clinical.domain.flow.QueueTicket;
import com.opeshealth.outpatient_clinical.domain.flow.QueueTicket.Movement;
import com.opeshealth.outpatient_clinical.domain.flow.QueueTicket.Status;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.ServicePoint;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcQueueRepository implements QueueRepository {
    private static final String T = "id, facility_id, patient_id, appointment_id, token_label, service_point_code, status, checked_in_at, exited_at, exit_reason, created_by, updated_at, version, assigned_clinician_id";
    private static final String P = "code, name_en, name_fr, active, created_by, created_at, updated_at, version, kind";
    private final JdbcTemplate jdbc;
    public JdbcQueueRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static QueueTicket mapT(ResultSet rs, int n) throws SQLException {
        return new QueueTicket(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("appointment_id"), rs.getString("token_label"), rs.getString("service_point_code"),
                Status.fromDb(rs.getString("status")), inst(rs, "checked_in_at"), inst(rs, "exited_at"), rs.getString("exit_reason"), rs.getString("created_by"), inst(rs, "updated_at"), rs.getLong("version"), List.of(), rs.getString("assigned_clinician_id"));
    }
    private static ServicePoint mapP(ResultSet rs, int n) throws SQLException {
        return new ServicePoint(rs.getString("code"), rs.getString("name_en"), rs.getString("name_fr"), rs.getBoolean("active"), rs.getString("created_by"), inst(rs, "created_at"), inst(rs, "updated_at"), rs.getLong("version"), rs.getString("kind"));
    }
    private List<Movement> movements(String t, String ticketId) {
        return jdbc.query("select seq, service_point_code, entered_at, called_at, served_at, left_at from outpatient_clinical.queue_movement where tenant_id = ? and ticket_id = ? order by seq",
                (rs, n) -> new Movement(rs.getInt("seq"), rs.getString("service_point_code"), inst(rs, "entered_at"), inst(rs, "called_at"), inst(rs, "served_at"), inst(rs, "left_at")), t, ticketId);
    }
    @Override public Optional<ServicePoint> findServicePoint(String t, String code) { return jdbc.query("select " + P + " from outpatient_clinical.service_point where tenant_id = ? and code = ?", JdbcQueueRepository::mapP, t, code).stream().findFirst(); }
    @Override public List<ServicePoint> servicePoints(String t) { return jdbc.query("select " + P + " from outpatient_clinical.service_point where tenant_id = ? order by code", JdbcQueueRepository::mapP, t); }
    @Override public void insertServicePoint(String t, ServicePoint p) {
        jdbc.update("insert into outpatient_clinical.service_point (tenant_id, " + P + ") values (?,?,?,?,?,?,?,?,?,?)", t, p.code(), p.nameEn(), p.nameFr(), p.active(), p.createdBy(), ts(p.createdAt()), ts(p.updatedAt()), p.version(), p.kind());
    }
    @Override public boolean updateServicePoint(String t, ServicePoint p, long expected) {
        return jdbc.update("update outpatient_clinical.service_point set name_en = ?, name_fr = ?, active = ?, kind = ?, updated_at = ?, version = ? where tenant_id = ? and code = ? and version = ?",
                p.nameEn(), p.nameFr(), p.active(), p.kind(), ts(p.updatedAt()), p.version(), t, p.code(), expected) == 1;
    }
    @Override public int nextToken(String t, String fac, String sp, LocalDate day) {
        Integer n = jdbc.queryForObject("insert into outpatient_clinical.queue_counter (tenant_id, facility_id, service_point_code, service_day, last_value) values (?,?,?,?,1) "
                + "on conflict (tenant_id, facility_id, service_point_code, service_day) do update set last_value = outpatient_clinical.queue_counter.last_value + 1 returning last_value",
                Integer.class, t, fac, sp, java.sql.Date.valueOf(day));
        return n == null ? 1 : n;
    }
    @Override public void insert(String t, QueueTicket x) {
        jdbc.update("insert into outpatient_clinical.queue_ticket (tenant_id, " + T + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, x.id(), x.facilityId(), x.patientId(), x.appointmentId(), x.tokenLabel(), x.servicePointCode(),
                x.status().db(), ts(x.checkedInAt()), ts(x.exitedAt()), x.exitReason(), x.createdBy(), ts(x.updatedAt()), x.version(), x.assignedClinicianId());
    }
    @Override public Optional<QueueTicket> find(String t, String id) {
        return jdbc.query("select " + T + " from outpatient_clinical.queue_ticket where tenant_id = ? and id = ?", JdbcQueueRepository::mapT, t, id).stream().findFirst().map(x -> x.withMovements(movements(t, id)));
    }
    @Override public boolean update(String t, QueueTicket x, long expected) {
        return jdbc.update("update outpatient_clinical.queue_ticket set service_point_code = ?, status = ?, exited_at = ?, exit_reason = ?, assigned_clinician_id = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                x.servicePointCode(), x.status().db(), ts(x.exitedAt()), x.exitReason(), x.assignedClinicianId(), ts(x.updatedAt()), x.version(), t, x.id(), expected) == 1;
    }
    @Override public void insertMovement(String t, String ticketId, Movement m) {
        jdbc.update("insert into outpatient_clinical.queue_movement (tenant_id, ticket_id, seq, service_point_code, entered_at, called_at, served_at, left_at) values (?,?,?,?,?,?,?,?)",
                t, ticketId, m.seq(), m.servicePointCode(), ts(m.enteredAt()), ts(m.calledAt()), ts(m.servedAt()), ts(m.leftAt()));
    }
    @Override public void updateMovement(String t, String ticketId, Movement m) {
        jdbc.update("update outpatient_clinical.queue_movement set called_at = ?, served_at = ?, left_at = ? where tenant_id = ? and ticket_id = ? and seq = ?", ts(m.calledAt()), ts(m.servedAt()), ts(m.leftAt()), t, ticketId, m.seq());
    }
    @Override public Page page(String t, Filter f, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + T + " from outpatient_clinical.queue_ticket where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (f.facilityId() != null) { sql.append(" and facility_id = ?"); args.add(f.facilityId()); }
        if (f.servicePointCode() != null) { sql.append(" and service_point_code = ?"); args.add(f.servicePointCode()); }
        if (f.status() != null) { sql.append(" and status = ?"); args.add(f.status().db()); }
        if (f.patientId() != null) { sql.append(" and patient_id = ?"); args.add(f.patientId()); }
        scope(sql, args, scope, "facility_id");
        after(sql, args, cursor, "checked_in_at", true);
        sql.append(" order by checked_in_at desc, id desc limit ?");
        args.add(limit + 1);
        List<QueueTicket> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcQueueRepository::mapT, args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); QueueTicket l = rows.get(rows.size() - 1); next = cursor(l.checkedInAt(), l.id()); }
        List<QueueTicket> withM = new ArrayList<>();
        for (QueueTicket x : rows) withM.add(x.withMovements(movements(t, x.id())));
        return new Page(withM, next);
    }
    @Override public List<QueueTicket> board(String t, String fac, String sp) {
        StringBuilder sql = new StringBuilder("select " + T + " from outpatient_clinical.queue_ticket where tenant_id = ? and facility_id = ? and status in ('waiting','called')");
        List<Object> args = new ArrayList<>(List.of(t, fac));
        if (sp != null && !sp.isBlank()) { sql.append(" and service_point_code = ?"); args.add(sp); }
        sql.append(" order by checked_in_at, id limit 200");
        return jdbc.query(sql.toString(), JdbcQueueRepository::mapT, args.toArray());
    }
    @Override public List<Count> counts(String t, Set<String> scope) {
        StringBuilder sql = new StringBuilder("select service_point_code, status, count(*) as n from outpatient_clinical.queue_ticket where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        scope(sql, args, scope, "facility_id");
        sql.append(" group by service_point_code, status order by service_point_code, status");
        return jdbc.query(sql.toString(), (rs, n) -> new Count(rs.getString("service_point_code"), rs.getString("status"), rs.getLong("n")), args.toArray());
    }
}
