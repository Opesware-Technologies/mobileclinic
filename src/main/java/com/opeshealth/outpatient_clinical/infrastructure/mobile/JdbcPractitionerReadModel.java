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
        return jdbc.query("select id, facility_id, patient_id, status, has_critical, version from diagnostics.lab_order where tenant_id = ? and id = ?",
                (rs, n) -> new LabResultRef(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("status"), rs.getBoolean("has_critical"),
                        rs.getLong("version")), t, id).stream().findFirst();
    }

    private static final String ACK_COLS = "id, lab_order_id, order_version, facility_id, patient_id, acknowledged_by, acknowledged_at, note";

    private static Acknowledgement ack(ResultSet rs, int n) throws SQLException {
        return new Acknowledgement(rs.getString("id"), rs.getString("lab_order_id"), rs.getLong("order_version"), rs.getString("facility_id"), rs.getString("patient_id"),
                rs.getString("acknowledged_by"), rs.getTimestamp("acknowledged_at").toInstant(), rs.getString("note"));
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
        jdbc.update("insert into outpatient_clinical.result_acknowledgement (tenant_id, " + ACK_COLS + ") values (?,?,?,?,?,?,?,?,?)",
                t, a.id(), a.labOrderId(), a.orderVersion(), a.facilityId(), a.patientId(), a.acknowledgedBy(), Timestamp.from(a.acknowledgedAt()), a.note());
    }

    @Override
    public List<Acknowledgement> acknowledgements(String t, String labOrderId) {
        return jdbc.query("select " + ACK_COLS + " from outpatient_clinical.result_acknowledgement where tenant_id = ? and lab_order_id = ? order by acknowledged_at desc, id desc limit 200",
                JdbcPractitionerReadModel::ack, t, labOrderId);
    }
}
