package com.opeshealth.hospital_operations.infrastructure;

import com.opeshealth.hospital_operations.application.WorkflowRepository;
import com.opeshealth.hospital_operations.domain.Workflow.*;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

public class JdbcWorkflowRepository implements WorkflowRepository {
    private static final String COLS = "id, facility_id, queue, dedupe_key, patient_id, patient_name, ref_type, ref_id, title, priority, quantity, detail::text as detail, status, created_at, updated_at, completed_at, completed_by_actor, version";
    private final JdbcTemplate jdbc;
    private final JsonMapper mapper;

    public JdbcWorkflowRepository(JdbcTemplate jdbc, JsonMapper mapper) { this.jdbc = jdbc; this.mapper = mapper; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }

    private WorkItem item(ResultSet rs, int n) throws SQLException {
        Map<String, String> detail = new LinkedHashMap<>();
        mapper.readTree(rs.getString("detail")).properties().forEach(e -> detail.put(e.getKey(), e.getValue().asString()));
        int q = rs.getInt("quantity");
        Integer quantity = rs.wasNull() ? null : q;
        return new WorkItem(rs.getString("id"), rs.getString("facility_id"), Queue.fromDb(rs.getString("queue")), rs.getString("dedupe_key"), rs.getString("patient_id"), rs.getString("patient_name"), rs.getString("ref_type"),
                rs.getString("ref_id"), rs.getString("title"), Priority.fromDb(rs.getString("priority")), quantity, detail, Status.fromDb(rs.getString("status")), inst(rs.getTimestamp("created_at")),
                inst(rs.getTimestamp("updated_at")), inst(rs.getTimestamp("completed_at")), rs.getString("completed_by_actor"), rs.getLong("version"));
    }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    @Override
    public boolean insertIfAbsent(String t, WorkItem i) {
        return jdbc.update("insert into hospital_operations.worklist_item (tenant_id, id, facility_id, queue, dedupe_key, patient_id, patient_name, ref_type, ref_id, title, priority, quantity, detail, status, created_at, updated_at, completed_at, completed_by_actor, version) "
                        + "values (?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?) on conflict (tenant_id, dedupe_key) do nothing",
                t, i.id(), i.facilityId(), i.queue().db(), i.dedupeKey(), i.patientId(), i.patientName(), i.refType(), i.refId(), i.title(), i.priority().db(), i.quantity(), mapper.writeValueAsString(i.detail()), i.status().db(),
                ts(i.createdAt()), ts(i.updatedAt()), ts(i.completedAt()), i.completedByActor(), i.version()) == 1;
    }

    @Override
    public Optional<WorkItem> find(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from hospital_operations.worklist_item where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), this::item, t, id).stream().findFirst();
    }

    @Override
    public Optional<WorkItem> findByDedupe(String t, String key, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from hospital_operations.worklist_item where tenant_id = ? and dedupe_key = ?" + (forUpdate ? " for update" : ""), this::item, t, key).stream().findFirst();
    }

    @Override
    public boolean save(String t, WorkItem before, WorkItem a) {
        return jdbc.update("update hospital_operations.worklist_item set status = ?, updated_at = ?, completed_at = ?, completed_by_actor = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.status().db(), ts(a.updatedAt()), ts(a.completedAt()), a.completedByActor(), t, a.id(), before.version()) > 0;
    }

    @Override
    public boolean closeByDedupe(String t, String key, Status to, Instant at, String actor, WorkItem placeholder) {
        int n = jdbc.update("update hospital_operations.worklist_item set status = ?, updated_at = ?, completed_at = ?, completed_by_actor = ?, version = version + 1 where tenant_id = ? and dedupe_key = ? and status = 'open'",
                to.db(), ts(at), ts(at), actor, t, key);
        if (n == 0 && placeholder != null) return insertIfAbsent(t, placeholder);
        return n > 0;
    }

    @Override
    public int closeOpenForPatient(String t, Queue queue, String patientId, Instant at, String actor) {
        return jdbc.update("update hospital_operations.worklist_item set status = 'done', updated_at = ?, completed_at = ?, completed_by_actor = ?, version = version + 1 where tenant_id = ? and queue = ? and patient_id = ? and status = 'open'",
                ts(at), ts(at), actor, t, queue.db(), patientId);
    }

    @Override
    public Page<WorkItem> list(String t, Queue queue, Status status, String patientId, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from hospital_operations.worklist_item where tenant_id = ? and queue = ? and status = ?");
        List<Object> args = new ArrayList<>(List.of(t, queue.db(), status.db()));
        if (patientId != null && !patientId.isBlank()) { sql.append(" and patient_id = ?"); args.add(patientId); }
        scope(sql, args, scope);
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (created_at, id) > (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by created_at, id limit ?");
        args.add(limit + 1);
        List<WorkItem> rows = new ArrayList<>(jdbc.query(sql.toString(), this::item, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            WorkItem last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return new Page<>(rows, next);
    }

    @Override
    public boolean markProcessed(String t, String consumer, String eventId) {
        return jdbc.update("insert into hospital_operations.processed_event (tenant_id, consumer, event_id) values (?,?,?) on conflict do nothing", t, consumer, eventId) == 1;
    }

    @Override
    public Optional<Offset> offset(String t, String consumer) {
        return jdbc.query("select last_at, last_event_id from hospital_operations.consumer_offset where tenant_id = ? and consumer = ?", (rs, n) -> new Offset(rs.getTimestamp(1).toInstant(), rs.getString(2)), t, consumer).stream().findFirst();
    }

    @Override
    public void saveOffset(String t, String consumer, Instant at, String eventId) {
        jdbc.update("insert into hospital_operations.consumer_offset (tenant_id, consumer, last_at, last_event_id) values (?,?,?,?) on conflict (tenant_id, consumer) do update set last_at = excluded.last_at, last_event_id = excluded.last_event_id", t, consumer, ts(at), eventId);
    }

    private static Stay stay(ResultSet rs, int n) throws SQLException {
        return new Stay(rs.getString("admission_id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("ward_category"), rs.getDate("admit_date").toLocalDate(),
                rs.getDate("discharge_date") == null ? null : rs.getDate("discharge_date").toLocalDate(), rs.getDate("next_night").toLocalDate());
    }

    @Override
    public void upsertStay(String t, Stay s) {
        jdbc.update("insert into hospital_operations.inpatient_stay (tenant_id, admission_id, facility_id, patient_id, ward_category, admit_date, discharge_date, next_night) values (?,?,?,?,?,?,?,?) on conflict (tenant_id, admission_id) do nothing",
                t, s.admissionId(), s.facilityId(), s.patientId(), s.wardCategory(), java.sql.Date.valueOf(s.admitDate()), s.dischargeDate() == null ? null : java.sql.Date.valueOf(s.dischargeDate()), java.sql.Date.valueOf(s.nextNight()));
    }

    @Override
    public void dischargeStay(String t, String admissionId, LocalDate date) {
        jdbc.update("update hospital_operations.inpatient_stay set discharge_date = ? where tenant_id = ? and admission_id = ? and discharge_date is null", java.sql.Date.valueOf(date), t, admissionId);
    }

    @Override
    public List<Stay> staysWithNightsDue(String t, LocalDate today, int limit) {
        java.sql.Date d = java.sql.Date.valueOf(today);
        return jdbc.query("select admission_id, facility_id, patient_id, ward_category, admit_date, discharge_date, next_night from hospital_operations.inpatient_stay where tenant_id = ? and "
                + "((discharge_date is null and next_night < ?) or (discharge_date is not null and next_night < greatest(discharge_date, admit_date + 1))) order by admit_date, admission_id limit ?", JdbcWorkflowRepository::stay, t, d, limit);
    }

    @Override
    public Optional<Stay> findStay(String t, String admissionId, boolean forUpdate) {
        return jdbc.query("select admission_id, facility_id, patient_id, ward_category, admit_date, discharge_date, next_night from hospital_operations.inpatient_stay where tenant_id = ? and admission_id = ?" + (forUpdate ? " for update" : ""),
                JdbcWorkflowRepository::stay, t, admissionId).stream().findFirst();
    }

    @Override
    public boolean recordBedDay(String t, String admissionId, LocalDate night, Instant at) {
        return jdbc.update("insert into hospital_operations.bed_day_charge (tenant_id, admission_id, night_date, charged_at) values (?,?,?,?) on conflict do nothing", t, admissionId, java.sql.Date.valueOf(night), ts(at)) == 1;
    }

    @Override
    public void advanceNextNight(String t, String admissionId, LocalDate next) {
        jdbc.update("update hospital_operations.inpatient_stay set next_night = ? where tenant_id = ? and admission_id = ? and next_night < ?", java.sql.Date.valueOf(next), t, admissionId, java.sql.Date.valueOf(next));
    }

    @Override
    public void insertAdministration(String t, String id, String facilityId, String patientId, String kind, String itemRef, String description, int quantity, String actor, Instant at) {
        jdbc.update("insert into hospital_operations.administration (tenant_id, id, facility_id, patient_id, kind, item_ref, description, quantity, administered_by_actor, administered_at) values (?,?,?,?,?,?,?,?,?,?)",
                t, id, facilityId, patientId, kind, itemRef, description, quantity, actor, ts(at));
    }
}
