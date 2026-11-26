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
        return jdbc.query("select critical_ack_minutes, escalate_to_actor, active, updated_by, updated_at, version, escalate_to_role, next_level_delay_minutes, charge_actor, charge_delay_minutes"
                + " from outpatient_clinical.result_escalation_setting where tenant_id = ?",
                (rs, n) -> new EscalationSetting(rs.getInt(1), rs.getString(2), rs.getBoolean(3), rs.getString(4), inst(rs, "updated_at"), rs.getLong(6), rs.getString(7),
                        (Integer) rs.getObject(8), rs.getString(9), (Integer) rs.getObject(10)), t).stream().findFirst();
    }

    @Override
    public void insertEscalationSetting(String t, EscalationSetting s) {
        jdbc.update("insert into outpatient_clinical.result_escalation_setting (tenant_id, critical_ack_minutes, escalate_to_actor, active, updated_by, updated_at, version, escalate_to_role,"
                + " next_level_delay_minutes, charge_actor, charge_delay_minutes) values (?,?,?,?,?,?,1,?,?,?,?)",
                t, s.criticalAckMinutes(), s.escalateToActor(), s.active(), s.updatedBy(), ts(s.updatedAt()), s.escalateToRole(), s.nextLevelDelayMinutes(), s.chargeActor(), s.chargeDelayMinutes());
    }

    @Override
    public boolean updateEscalationSetting(String t, EscalationSetting s, long expectedVersion) {
        return jdbc.update("update outpatient_clinical.result_escalation_setting set critical_ack_minutes = ?, escalate_to_actor = ?, active = ?, updated_by = ?, updated_at = ?,"
                + " escalate_to_role = ?, next_level_delay_minutes = ?, charge_actor = ?, charge_delay_minutes = ?, version = version + 1 where tenant_id = ? and version = ?",
                s.criticalAckMinutes(), s.escalateToActor(), s.active(), s.updatedBy(), ts(s.updatedAt()), s.escalateToRole(), s.nextLevelDelayMinutes(), s.chargeActor(),
                s.chargeDelayMinutes(), t, expectedVersion) == 1;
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
    public List<Due> dueCriticalEscalation(String t, Instant releasedBefore, int level, int limit) {
        return jdbc.query("select lo.id, lo.version, lo.facility_id, lo.requested_by_actor, lo.completed_at from diagnostics.lab_order lo where lo.tenant_id = ? and lo.status = 'completed'"
                + " and lo.has_critical and lo.completed_at is not null and lo.completed_at <= ?" + UNACKED
                + " and not exists (select 1 from outpatient_clinical.result_routing r where r.tenant_id = lo.tenant_id and r.lab_order_id = lo.id and r.order_version = lo.version and r.level = ?)"
                + " order by lo.completed_at, lo.id limit ?", (rs, n) -> due(rs), t, ts(releasedBefore), level, limit);
    }

    @Override
    public boolean lockEscalationRun(String t) {
        return !jdbc.queryForList("select tenant_id from outpatient_clinical.result_escalation_setting where tenant_id = ? for update skip locked", String.class, t).isEmpty();
    }

    /** Active members of the tenant at the facility currently holding {@code role} (latest grant/revoke event wins), as in the platform staff directory. */
    private static final String ROLE_HOLDERS = "select m.subject_id from platform.user_memberships m where m.tenant_id = ? and m.status = 'active'"
            + " and (? = any(m.facility_ids) or '*' = any(m.facility_ids))"
            + " and exists (select 1 from (select distinct on (e.role_key) e.action from platform.role_assignment_events e where e.tenant_id = m.tenant_id and e.subject_id = m.subject_id"
            + " and e.role_key = ? order by e.role_key, e.seq desc) x where x.action = 'grant')";

    @Override
    public List<String> onCall(String t, String role, String facilityId, Instant at) {
        if (facilityId == null) return List.of();
        List<String> rostered = jdbc.queryForList("select h.subject_id from (" + ROLE_HOLDERS + ") h where exists (select 1 from workforce.shift sh where sh.tenant_id = ? and sh.user_id = h.subject_id"
                + " and sh.status in ('scheduled', 'active') and sh.start_time <= ? and sh.end_time > ? and (sh.facility_id is null or sh.facility_id = ?)) order by h.subject_id limit 20",
                String.class, t, facilityId, role, t, ts(at), ts(at), facilityId);
        if (!rostered.isEmpty()) return rostered;
        return jdbc.queryForList(ROLE_HOLDERS + " order by m.subject_id limit 20", String.class, t, facilityId, role);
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

    // ---- NEWS2 alert window ------------------------------------------------------------------------------------------------------
    @Override
    public Optional<News2AlertSetting> news2AlertSetting(String t) {
        return jdbc.query("select alert_window_minutes, observation_interval_minutes, updated_by, updated_at, version from outpatient_clinical.news2_alert_setting where tenant_id = ?",
                (rs, n) -> new News2AlertSetting(rs.getInt(1), (Integer) rs.getObject(2), rs.getString(3), inst(rs, "updated_at"), rs.getLong(5)), t).stream().findFirst();
    }

    @Override
    public void insertNews2AlertSetting(String t, News2AlertSetting s) {
        jdbc.update("insert into outpatient_clinical.news2_alert_setting (tenant_id, alert_window_minutes, observation_interval_minutes, updated_by, updated_at, version) values (?,?,?,?,?,1)",
                t, s.alertWindowMinutes(), s.observationIntervalMinutes(), s.updatedBy(), ts(s.updatedAt()));
    }

    @Override
    public boolean updateNews2AlertSetting(String t, News2AlertSetting s, long expectedVersion) {
        return jdbc.update("update outpatient_clinical.news2_alert_setting set alert_window_minutes = ?, observation_interval_minutes = ?, updated_by = ?, updated_at = ?, version = version + 1"
                + " where tenant_id = ? and version = ?", s.alertWindowMinutes(), s.observationIntervalMinutes(), s.updatedBy(), ts(s.updatedAt()), t, expectedVersion) == 1;
    }

    @Override
    public Set<String> news2EscalationTriggers(String t) {
        return new java.util.TreeSet<>(jdbc.queryForList("select trigger_code from inpatient_acute.news2_escalation_level where tenant_id = ?", String.class, t));
    }

    @Override
    public long news2ObservationsDue(String t, Scope s, Instant observedBefore) {
        StringBuilder sql = new StringBuilder("select count(distinct a.patient_id) from inpatient_acute.admission a where a.tenant_id = ? and a.status = 'admitted'"
                + " and coalesce((select max(v.recorded_at) from outpatient_clinical.triage_vitals v where v.tenant_id = a.tenant_id and v.patient_id = a.patient_id"
                + " and v.news2_status = 'computed' and v.recorded_at >= a.admitted_at), a.admitted_at) < ?");
        List<Object> args = new ArrayList<>(List.of(t, ts(observedBefore)));
        scope(sql, args, "a.facility_id", s);
        return count(sql, args);
    }

    @Override
    public long news2Escalations(String t, Scope s, Instant since, Set<String> triggers) {
        if (triggers.isEmpty()) return 0;
        StringBuilder sql = new StringBuilder("select count(distinct v.patient_id) from outpatient_clinical.triage_vitals v where v.tenant_id = ? and v.news2_status = 'computed' and v.recorded_at >= ?");
        List<Object> args = new ArrayList<>(List.of(t, ts(since)));
        in(sql, args, "v.news2_trigger", triggers);
        scope(sql, args, "v.facility_id", s);
        return count(sql, args);
    }

    // ---- radiographer / cashier ----------------------------------------------------------------------------------------------------
    @Override
    public long radiologyStudies(String t, Scope s, Set<String> statuses, Instant orderedFrom) {
        StringBuilder sql = new StringBuilder("select count(*) from diagnostics.radiology_study where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        in(sql, args, "status", statuses);
        if (orderedFrom != null) { sql.append(" and ordered_at >= ?"); args.add(ts(orderedFrom)); }
        scope(sql, args, "facility_id", s);
        return count(sql, args);
    }

    @Override
    public long paymentCollections(String t, Scope s, Set<String> statuses, Instant from) {
        StringBuilder sql = new StringBuilder("select count(*) from revenue_cycle.payment_collection where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        in(sql, args, "status", statuses);
        if (from != null) { sql.append(" and requested_at >= ?"); args.add(ts(from)); }
        scope(sql, args, "facility_id", s);
        return count(sql, args);
    }

    @Override
    public long[] paymentsSince(String t, Scope s, Instant from) {
        StringBuilder sql = new StringBuilder("select count(*), coalesce(sum(amount), 0) from revenue_cycle.payment where tenant_id = ? and paid_at >= ?");
        List<Object> args = new ArrayList<>(List.of(t, ts(from)));
        scope(sql, args, "facility_id", s);
        return jdbc.queryForObject(sql.toString(), (rs, n) -> new long[] {rs.getLong(1), rs.getLong(2)}, args.toArray());
    }

    // ---- pinned alert strip ----------------------------------------------------------------------------------------------------------
    @Override
    public List<AlertItem> criticalResultsAwaitingAck(String t, Scope s, String actor, Instant now, int limit) {
        StringBuilder sql = new StringBuilder("select lo.id, lo.facility_id, lo.completed_at from diagnostics.lab_order lo where lo.tenant_id = ? and lo.status = 'completed' and lo.has_critical"
                + " and lo.completed_at is not null" + UNACKED + " and (lo.requested_by_actor = ? or exists (select 1 from outpatient_clinical.result_cover c where c.tenant_id = lo.tenant_id"
                + " and c.principal = lo.requested_by_actor and c.cover_actor = ? and c.ended_at is null and c.valid_from <= ? and (c.valid_to is null or c.valid_to > ?)))");
        List<Object> args = new ArrayList<>(List.of(t, actor, actor, ts(now), ts(now)));
        scope(sql, args, "lo.facility_id", s);
        sql.append(" order by lo.completed_at, lo.id limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), (rs, n) -> new AlertItem("critical_result_unacknowledged", "urgent", "lab_order", rs.getString(1), rs.getString(2), inst(rs, "completed_at")), args.toArray());
    }

    @Override
    public List<AlertItem> news2EscalationsFor(String t, Scope s, String actor, Instant since, int limit) {
        StringBuilder sql = new StringBuilder("select ref_id, facility_id, created_at from platform.staff_notification where tenant_id = ? and recipient_actor = ?"
                + " and message_key = 'news2.escalation_required' and read_at is null and created_at >= ?");
        List<Object> args = new ArrayList<>(List.of(t, actor, ts(since)));
        scope(sql, args, "facility_id", s);   // dashboard facility scope: never surface escalations from facilities the caller cannot (or no longer) access
        sql.append(" order by created_at desc, id limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), (rs, n) -> new AlertItem("news2_escalation", "urgent", "triage_vitals", rs.getString(1), rs.getString(2), inst(rs, "created_at")), args.toArray());
    }

    @Override
    public List<AlertItem> activeEmergencyCodes(String t, Scope s, Set<String> roles, int limit) {
        if (roles.isEmpty()) return List.of();
        StringBuilder sql = new StringBuilder("select b.id, b.facility_id, b.raised_at, b.severity from hospital_operations.emergency_code_broadcast b join hospital_operations.emergency_code c"
                + " on c.tenant_id = b.tenant_id and c.id = b.code_id where b.tenant_id = ? and b.status = 'active' and c.audience_roles && ?::text[]");
        List<Object> args = new ArrayList<>(List.of(t, "{" + String.join(",", roles) + "}"));
        scope(sql, args, "b.facility_id", s);
        sql.append(" order by b.raised_at desc, b.id limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), (rs, n) -> new AlertItem("emergency_code", rs.getString(4), "emergency_code_broadcast", rs.getString(1), rs.getString(2), inst(rs, "raised_at")), args.toArray());
    }
}
