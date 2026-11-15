package com.opeshealth.hospital_operations.infrastructure;

import com.opeshealth.hospital_operations.application.EmergencyRepository;
import com.opeshealth.hospital_operations.application.OperationsRepository.Page;
import com.opeshealth.hospital_operations.domain.Emergency.*;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcEmergencyRepository implements EmergencyRepository {
    private static final String COLS = "id, facility_id, code_type, title, location, ward_id, patient_id, patient_name, initiator_name, initiator_role, initiated_by_actor, initiated_at, notes, status, resolved_at, resolved_by, delivery_status, version";
    private final JdbcTemplate jdbc;

    public JdbcEmergencyRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant ts(Timestamp t) { return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private Broadcast header(ResultSet rs, List<Ack> acks, List<ChecklistItem> items) throws SQLException {
        return new Broadcast(rs.getString("id"), rs.getString("facility_id"), Code.fromDb(rs.getString("code_type")), rs.getString("title"), rs.getString("location"), rs.getString("ward_id"), rs.getString("patient_id"),
                rs.getString("patient_name"), rs.getString("initiator_name"), rs.getString("initiator_role"), rs.getString("initiated_by_actor"), ts(rs.getTimestamp("initiated_at")), rs.getString("notes"),
                Status.fromDb(rs.getString("status")), acks, items, ts(rs.getTimestamp("resolved_at")), rs.getString("resolved_by"), Delivery.QUEUED, rs.getLong("version"));
    }

    @Override
    public void insert(String t, Broadcast b) {
        jdbc.update("insert into hospital_operations.emergency_broadcast (tenant_id, id, facility_id, code_type, title, location, ward_id, patient_id, patient_name, initiator_name, initiator_role, initiated_by_actor, initiated_at, notes, status, resolved_at, resolved_by, delivery_status, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, b.id(), b.facilityId(), b.codeType().db(), b.title(), b.location(), b.wardId(), b.patientId(), b.patientName(), b.initiatorName(), b.initiatorRole(), b.initiatedByActor(), ts(b.initiatedAt()), b.notes(),
                b.status().db(), ts(b.resolvedAt()), b.resolvedBy(), b.delivery().db(), b.version());
        for (Ack a : b.acknowledgedBy()) insertAck(t, b.id(), a);
        int pos = 0;
        for (ChecklistItem c : b.checklist()) {
            jdbc.update("insert into hospital_operations.emergency_broadcast_checklist (tenant_id, broadcast_id, item_id, position, label, checked, checked_by, checked_at) values (?,?,?,?,?,?,?,?)",
                    t, b.id(), c.id(), pos++, c.label(), c.checked(), c.checkedBy(), ts(c.checkedAt()));
        }
    }

    private void insertAck(String t, String id, Ack a) {
        jdbc.update("insert into hospital_operations.emergency_broadcast_ack (tenant_id, broadcast_id, name, role, acknowledged_at) values (?,?,?,?,?)", t, id, a.name(), a.role(), ts(a.at()));
    }

    @Override
    public Optional<Broadcast> find(String t, String id, boolean forUpdate) {
        var heads = jdbc.query("select " + COLS + " from hospital_operations.emergency_broadcast where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), (rs, n) -> header(rs, List.of(), List.of()), t, id);
        if (heads.isEmpty()) return Optional.empty();
        return Optional.of(withChildren(t, heads).get(0));
    }

    /** Re-reads the header columns through a typed copy with its acknowledgements and checklist (two queries for the whole page). */
    private List<Broadcast> withChildren(String t, List<Broadcast> heads) {
        if (heads.isEmpty()) return heads;
        String in = String.join(",", Collections.nCopies(heads.size(), "?"));
        List<Object> args = new ArrayList<>();
        args.add(t);
        heads.forEach(h -> args.add(h.id()));
        Map<String, List<Ack>> acks = new HashMap<>();
        jdbc.query("select broadcast_id, name, role, acknowledged_at from hospital_operations.emergency_broadcast_ack where tenant_id = ? and broadcast_id in (" + in + ") order by acknowledged_at, name",
                rs -> { acks.computeIfAbsent(rs.getString("broadcast_id"), k -> new ArrayList<>()).add(new Ack(rs.getString("name"), rs.getString("role"), ts(rs.getTimestamp("acknowledged_at")))); }, args.toArray());
        Map<String, List<ChecklistItem>> items = new HashMap<>();
        jdbc.query("select broadcast_id, item_id, label, checked, checked_by, checked_at from hospital_operations.emergency_broadcast_checklist where tenant_id = ? and broadcast_id in (" + in + ") order by position",
                rs -> { items.computeIfAbsent(rs.getString("broadcast_id"), k -> new ArrayList<>()).add(new ChecklistItem(rs.getString("item_id"), rs.getString("label"), rs.getBoolean("checked"), rs.getString("checked_by"), ts(rs.getTimestamp("checked_at")))); }, args.toArray());
        List<Broadcast> out = new ArrayList<>();
        for (Broadcast h : heads) {
            out.add(new Broadcast(h.id(), h.facilityId(), h.codeType(), h.title(), h.location(), h.wardId(), h.patientId(), h.patientName(), h.initiatorName(), h.initiatorRole(), h.initiatedByActor(), h.initiatedAt(), h.notes(),
                    h.status(), acks.getOrDefault(h.id(), List.of()), items.getOrDefault(h.id(), List.of()), h.resolvedAt(), h.resolvedBy(), h.delivery(), h.version()));
        }
        return out;
    }

    @Override
    public boolean save(String t, Broadcast before, Broadcast after) {
        int n = jdbc.update("update hospital_operations.emergency_broadcast set status = ?, resolved_at = ?, resolved_by = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                after.status().db(), ts(after.resolvedAt()), after.resolvedBy(), t, before.id(), before.version());
        if (n == 0) return false;
        Set<String> known = new HashSet<>();
        before.acknowledgedBy().forEach(a -> known.add(a.name()));
        for (Ack a : after.acknowledgedBy()) if (!known.contains(a.name())) insertAck(t, before.id(), a);
        Map<String, ChecklistItem> was = new HashMap<>();
        before.checklist().forEach(c -> was.put(c.id(), c));
        for (ChecklistItem c : after.checklist()) {
            if (!c.equals(was.get(c.id()))) {
                jdbc.update("update hospital_operations.emergency_broadcast_checklist set checked = ?, checked_by = ?, checked_at = ? where tenant_id = ? and broadcast_id = ? and item_id = ?",
                        c.checked(), c.checkedBy(), ts(c.checkedAt()), t, before.id(), c.id());
            }
        }
        return true;
    }

    @Override
    public Page<Broadcast> list(String t, Status status, Code code, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from hospital_operations.emergency_broadcast where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        if (code != null) { sql.append(" and code_type = ?"); args.add(code.db()); }
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and facility_id is null");
            else { sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
        }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (initiated_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by initiated_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Broadcast> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, n) -> header(rs, List.of(), List.of()), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Broadcast last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.initiatedAt() + "|" + last.id()).getBytes());
        }
        return new Page<>(withChildren(t, rows), next);
    }
}
