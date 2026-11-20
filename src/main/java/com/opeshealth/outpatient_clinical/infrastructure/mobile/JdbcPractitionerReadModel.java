package com.opeshealth.outpatient_clinical.infrastructure.mobile;

import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Cross-schema read model for the mobile practitioner screens (like analytics_ai's population read model): counts and ids only. RLS comes from the surrounding
 * tenant transaction; the tenant is in every predicate too. The only table written is outpatient_clinical.result_acknowledgement (this module's own).
 */
public class JdbcPractitionerReadModel implements PractitionerReadModel {
    private final JdbcTemplate jdbc;

    public JdbcPractitionerReadModel(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static void scope(StringBuilder sql, List<Object> args, String col, Scope s) {
        if (s.single()) { sql.append(" and ").append(col).append(" = ?"); args.add(s.facilityIds().iterator().next()); return; }
        if (s.facilityIds().contains(TenantContext.ALL_FACILITIES)) return;
        if (s.facilityIds().isEmpty()) { sql.append(" and ").append(col).append(" is null"); return; }
        sql.append(" and (").append(col).append(" is null or ").append(col).append(" in (").append(String.join(",", Collections.nCopies(s.facilityIds().size(), "?"))).append("))");
        args.addAll(s.facilityIds());
    }

    private static void in(StringBuilder sql, List<Object> args, String col, Set<String> values) {
        if (values.isEmpty()) return;
        sql.append(" and ").append(col).append(" in (").append(String.join(",", Collections.nCopies(values.size(), "?"))).append(")");
        args.addAll(values);
    }

    private long count(StringBuilder sql, List<Object> args) {
        Long n = jdbc.queryForObject(sql.toString(), Long.class, args.toArray());
        return n == null ? 0 : n;
    }

    @Override
    public long queueTickets(String t, Scope s, String status) {
        StringBuilder sql = new StringBuilder("select count(*) from outpatient_clinical.queue_ticket where tenant_id = ? and status = ?");
        List<Object> args = new ArrayList<>(List.of(t, status));
        scope(sql, args, "facility_id", s);
        return count(sql, args);
    }

    @Override
    public long openWorklist(String t, Scope s, String queue, Set<String> priorities) {
        StringBuilder sql = new StringBuilder("select count(*) from hospital_operations.worklist_item where tenant_id = ? and queue = ? and status = 'open'");
        List<Object> args = new ArrayList<>(List.of(t, queue));
        in(sql, args, "priority", priorities);
        scope(sql, args, "facility_id", s);
        return count(sql, args);
    }

    @Override
    public Optional<Integer> emarWindowMinutes(String t) {
        return jdbc.queryForList("select window_minutes from orders_medication.emar_config where tenant_id = ?", Integer.class, t).stream().findFirst();
    }

    @Override
    public long scheduledDoses(String t, Scope s, Instant from, Instant to) {
        StringBuilder sql = new StringBuilder("select count(*) from orders_medication.emar_administration where tenant_id = ? and status = 'scheduled'");
        List<Object> args = new ArrayList<>(List.of(t));
        if (from != null) { sql.append(" and scheduled_at >= ?"); args.add(Timestamp.from(from)); }
        if (to != null) { sql.append(" and scheduled_at < ?"); args.add(Timestamp.from(to)); }
        scope(sql, args, "facility_id", s);
        return count(sql, args);
    }

    @Override
    public long labOrders(String t, Scope s, Set<String> statuses, Set<String> urgencies) {
        StringBuilder sql = new StringBuilder("select count(*) from diagnostics.lab_order where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        in(sql, args, "status", statuses);
        in(sql, args, "urgency", urgencies);
        scope(sql, args, "facility_id", s);
        return count(sql, args);
    }

    @Override
    public long criticalResultsUnacknowledged(String t, Scope s) {
        StringBuilder sql = new StringBuilder("select count(*) from diagnostics.lab_order lo where lo.tenant_id = ? and lo.status = 'completed' and lo.has_critical"
                + " and not exists (select 1 from outpatient_clinical.result_acknowledgement a where a.tenant_id = lo.tenant_id and a.lab_order_id = lo.id and a.order_version = lo.version)");
        List<Object> args = new ArrayList<>(List.of(t));
        scope(sql, args, "lo.facility_id", s);
        return count(sql, args);
    }

    @Override
    public long unsignedInboxTasks(String t, Scope s, String assignedClinician) {
        StringBuilder sql = new StringBuilder("select count(*) from outpatient_clinical.clinician_inbox_task where tenant_id = ? and status in ('pending', 'escalated') and assigned_clinician = ?");
        List<Object> args = new ArrayList<>(List.of(t, assignedClinician));
        scope(sql, args, "facility_id", s);
        return count(sql, args);
    }

    @Override
    public Optional<LabResultRef> labOrder(String t, String id) {
        return jdbc.query("select id, facility_id, patient_id, status, has_critical, version, requested_by_actor, completed_at, test_name, accession_number from diagnostics.lab_order where tenant_id = ? and id = ?",
                (rs, n) -> new LabResultRef(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("status"), rs.getBoolean("has_critical"),
                        rs.getLong("version"), rs.getString("requested_by_actor"), inst(rs, "completed_at"), rs.getString("test_name"), rs.getString("accession_number")), t, id).stream().findFirst();
    }

    private static final String ACK_COLS = "id, lab_order_id, order_version, facility_id, patient_id, acknowledged_by, acknowledged_at, note, acting_as";

    private static Acknowledgement ack(ResultSet rs, int n) throws SQLException {
        return new Acknowledgement(rs.getString("id"), rs.getString("lab_order_id"), rs.getLong("order_version"), rs.getString("facility_id"), rs.getString("patient_id"),
                rs.getString("acknowledged_by"), rs.getTimestamp("acknowledged_at").toInstant(), rs.getString("note"), rs.getString("acting_as"));
    }

    @Override
    public Optional<Acknowledgement> acknowledgement(String t, String id) {
        return jdbc.query("select " + ACK_COLS + " from outpatient_clinical.result_acknowledgement where tenant_id = ? and id = ?", JdbcPractitionerReadModel::ack, t, id).stream().findFirst();
    }

    @Override
    public boolean acknowledged(String t, String labOrderId, long orderVersion, String actor) {
        Long n = jdbc.queryForObject("select count(*) from outpatient_clinical.result_acknowledgement where tenant_id = ? and lab_order_id = ? and order_version = ? and acknowledged_by = ?",
                Long.class, t, labOrderId, orderVersion, actor);
        return n != null && n > 0;
    }

    @Override
    public void insertAcknowledgement(String t, Acknowledgement a) {
        jdbc.update("insert into outpatient_clinical.result_acknowledgement (tenant_id, " + ACK_COLS + ") values (?,?,?,?,?,?,?,?,?,?)",
                t, a.id(), a.labOrderId(), a.orderVersion(), a.facilityId(), a.patientId(), a.acknowledgedBy(), Timestamp.from(a.acknowledgedAt()), a.note(), a.actingAs());
    }

    @Override
    public List<Acknowledgement> acknowledgements(String t, String labOrderId) {
        return jdbc.query("select " + ACK_COLS + " from outpatient_clinical.result_acknowledgement where tenant_id = ? and lab_order_id = ? order by acknowledged_at desc, id desc limit 200",
                JdbcPractitionerReadModel::ack, t, labOrderId);
    }

    private static Instant inst(ResultSet rs, String col) throws SQLException { Timestamp ts = rs.getTimestamp(col); return ts == null ? null : ts.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    // ---- closed loop (C-12): writes only this module's own tables; lab_order / lab_critical_escalation are read-only ----------------
    private static final String COVER_COLS = "id, principal, cover_actor, kind, valid_from, valid_to, created_by, created_at, ended_by, ended_at, version";

    private static Cover cover(ResultSet rs, int n) throws SQLException {
        return new Cover(rs.getString("id"), rs.getString("principal"), rs.getString("cover_actor"), rs.getString("kind"), inst(rs, "valid_from"), inst(rs, "valid_to"),
                rs.getString("created_by"), inst(rs, "created_at"), rs.getString("ended_by"), inst(rs, "ended_at"), rs.getLong("version"));
    }

    @Override
    public List<Cover> activeCovers(String t, String principal, Instant at) {
        return jdbc.query("select " + COVER_COLS + " from outpatient_clinical.result_cover where tenant_id = ? and principal = ? and ended_at is null and valid_from <= ?"
                + " and (valid_to is null or valid_to > ?) order by valid_from, id limit 50", JdbcPractitionerReadModel::cover, t, principal, ts(at), ts(at));
    }

    @Override
    public Optional<Cover> cover(String t, String id) {
        return jdbc.query("select " + COVER_COLS + " from outpatient_clinical.result_cover where tenant_id = ? and id = ?", JdbcPractitionerReadModel::cover, t, id).stream().findFirst();
    }

    @Override
    public List<Cover> covers(String t, String actor, int limit) {
        if (actor == null) return jdbc.query("select " + COVER_COLS + " from outpatient_clinical.result_cover where tenant_id = ? order by created_at desc, id desc limit ?",
                JdbcPractitionerReadModel::cover, t, limit);
        return jdbc.query("select " + COVER_COLS + " from outpatient_clinical.result_cover where tenant_id = ? and (principal = ? or cover_actor = ?) order by created_at desc, id desc limit ?",
                JdbcPractitionerReadModel::cover, t, actor, actor, limit);
    }

    @Override
    public void insertCover(String t, Cover c) {
        jdbc.update("insert into outpatient_clinical.result_cover (tenant_id, " + COVER_COLS + ") values (?,?,?,?,?,?,?,?,?,?,?,?)", t, c.id(), c.principal(), c.coverActor(), c.kind(),
                ts(c.validFrom()), ts(c.validTo()), c.createdBy(), ts(c.createdAt()), c.endedBy(), ts(c.endedAt()), c.version());
    }

    @Override
    public boolean endCover(String t, String id, String actor, Instant at, long expectedVersion) {
        return jdbc.update("update outpatient_clinical.result_cover set ended_by = ?, ended_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and ended_at is null",
                actor, ts(at), t, id, expectedVersion) == 1;
    }

    @Override
    public Optional<EscalationSetting> escalationSetting(String t) {
        return jdbc.query("select critical_ack_minutes, escalate_to_actor, active, updated_by, updated_at, version from outpatient_clinical.result_escalation_setting where tenant_id = ?",
                (rs, n) -> new EscalationSetting(rs.getInt(1), rs.getString(2), rs.getBoolean(3), rs.getString(4), inst(rs, "updated_at"), rs.getLong(6)), t).stream().findFirst();
    }

    @Override
    public void insertEscalationSetting(String t, EscalationSetting s) {
        jdbc.update("insert into outpatient_clinical.result_escalation_setting (tenant_id, critical_ack_minutes, escalate_to_actor, active, updated_by, updated_at, version) values (?,?,?,?,?,?,1)",
                t, s.criticalAckMinutes(), s.escalateToActor(), s.active(), s.updatedBy(), ts(s.updatedAt()));
    }

    @Override
    public boolean updateEscalationSetting(String t, EscalationSetting s, long expectedVersion) {
        return jdbc.update("update outpatient_clinical.result_escalation_setting set critical_ack_minutes = ?, escalate_to_actor = ?, active = ?, updated_by = ?, updated_at = ?, version = version + 1"
                + " where tenant_id = ? and version = ?", s.criticalAckMinutes(), s.escalateToActor(), s.active(), s.updatedBy(), ts(s.updatedAt()), t, expectedVersion) == 1;
    }

    private static final String UNACKED = " and not exists (select 1 from outpatient_clinical.result_acknowledgement a where a.tenant_id = lo.tenant_id and a.lab_order_id = lo.id and a.order_version = lo.version)";

    private static Due due(ResultSet rs) throws SQLException {
        return new Due(rs.getString("id"), rs.getLong("version"), rs.getString("facility_id"), rs.getString("requested_by_actor"), inst(rs, "completed_at"));
    }

    @Override
    public List<java.util.Map.Entry<Due, String>> dueCoverRouting(String t, Instant now, int limit) {
        return jdbc.query("select lo.id, lo.version, lo.facility_id, lo.requested_by_actor, lo.completed_at, c.cover_actor from diagnostics.lab_order lo"
                + " join outpatient_clinical.result_cover c on c.tenant_id = lo.tenant_id and c.principal = lo.requested_by_actor and c.ended_at is null and c.valid_from <= ?"
                + " and (c.valid_to is null or c.valid_to > ?) and c.valid_from <= lo.completed_at"
                + " where lo.tenant_id = ? and lo.status = 'completed' and lo.completed_at is not null" + UNACKED
                + " and not exists (select 1 from outpatient_clinical.result_routing r where r.tenant_id = lo.tenant_id and r.lab_order_id = lo.id and r.order_version = lo.version and r.level = 0 and r.recipient = c.cover_actor)"
                + " order by lo.completed_at, lo.id limit ?", (rs, n) -> java.util.Map.entry(due(rs), rs.getString("cover_actor")), ts(now), ts(now), t, limit);
    }

    @Override
    public List<Due> dueCriticalEscalation(String t, Instant releasedBefore, int limit) {
        return jdbc.query("select lo.id, lo.version, lo.facility_id, lo.requested_by_actor, lo.completed_at from diagnostics.lab_order lo where lo.tenant_id = ? and lo.status = 'completed'"
                + " and lo.has_critical and lo.completed_at is not null and lo.completed_at <= ?" + UNACKED
                + " and not exists (select 1 from outpatient_clinical.result_routing r where r.tenant_id = lo.tenant_id and r.lab_order_id = lo.id and r.order_version = lo.version and r.level = 1)"
                + " order by lo.completed_at, lo.id limit ?", (rs, n) -> due(rs), t, ts(releasedBefore), limit);
    }

    @Override
    public boolean insertRouting(String t, Due d, int level, String recipient, Instant at) {
        return jdbc.update("insert into outpatient_clinical.result_routing (tenant_id, lab_order_id, order_version, level, recipient, facility_id, routed_at) values (?,?,?,?,?,?,?) on conflict do nothing",
                t, d.labOrderId(), d.orderVersion(), level, recipient, d.facilityId(), ts(at)) == 1;
    }

    @Override
    public List<Routing> routings(String t, String labOrderId) {
        return jdbc.query("select order_version, level, recipient, routed_at from outpatient_clinical.result_routing where tenant_id = ? and lab_order_id = ? order by routed_at, level, recipient limit 200",
                (rs, n) -> new Routing(rs.getLong(1), rs.getInt(2), rs.getString(3), inst(rs, "routed_at")), t, labOrderId);
    }

    @Override
    public List<Communication> communications(String t, String labOrderId) {
        return jdbc.query("select id, result_version_no, recorded_by_actor, called_person_name, called_person_role, method, called_at, read_back_confirmed, recorded_at"
                + " from diagnostics.lab_critical_escalation where tenant_id = ? and lab_order_id = ? order by recorded_at, id limit 200",
                (rs, n) -> new Communication(rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), inst(rs, "called_at"), rs.getBoolean(8),
                        inst(rs, "recorded_at")), t, labOrderId);
    }
}
