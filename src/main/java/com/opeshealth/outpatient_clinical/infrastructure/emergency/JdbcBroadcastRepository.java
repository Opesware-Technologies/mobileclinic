package com.opeshealth.outpatient_clinical.infrastructure.emergency;

import com.opeshealth.outpatient_clinical.application.emergency.BroadcastRepository;
import com.opeshealth.outpatient_clinical.domain.emergency.Broadcast.*;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter of the emergency broadcast tables. RLS comes from the surrounding tenant transaction; the tenant is also in every predicate. */
public class JdbcBroadcastRepository implements BroadcastRepository {
    private static final String COLS = "id, facility_id, code_type, title, location, ward_id, patient_id, notes, status, initiated_by, initiated_role, initiated_at, resolved_by, resolved_at, updated_at, version";
    private static final String TPL = "code_type, array(select jsonb_array_elements_text(items)) as items, updated_by, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcBroadcastRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }

    private static Header header(ResultSet rs, int n) throws SQLException {
        return new Header(rs.getString("id"), rs.getString("facility_id"), Code.fromDb(rs.getString("code_type")), rs.getString("title"), rs.getString("location"), rs.getString("ward_id"), rs.getString("patient_id"),
                rs.getString("notes"), Status.fromDb(rs.getString("status")), rs.getString("initiated_by"), rs.getString("initiated_role"), ts(rs, "initiated_at"), rs.getString("resolved_by"), ts(rs, "resolved_at"),
                ts(rs, "updated_at"), rs.getLong("version"));
    }

    private static Template template(ResultSet rs, int n) throws SQLException {
        Object[] a = (Object[]) rs.getArray("items").getArray();
        return new Template(Code.fromDb(rs.getString("code_type")), Arrays.stream(a).map(String::valueOf).toList(), rs.getString("updated_by"), ts(rs, "updated_at"), rs.getLong("version"));
    }

    private String itemsJson(List<String> items) {
        return jdbc.queryForObject("select to_jsonb(?::text[])::text", String.class, (Object) items.toArray(new String[0]));
    }

    @Override
    public Optional<Template> template(String t, Code code, boolean forUpdate) {
        return jdbc.query("select " + TPL + " from outpatient_clinical.emergency_checklist_template where tenant_id = ? and code_type = ?" + (forUpdate ? " for update" : ""), JdbcBroadcastRepository::template, t, code.db()).stream().findFirst();
    }

    @Override
    public List<Template> templates(String t) {
        return jdbc.query("select " + TPL + " from outpatient_clinical.emergency_checklist_template where tenant_id = ? order by code_type", JdbcBroadcastRepository::template, t);
    }

    @Override
    public void insertTemplate(String t, Template x) {
        jdbc.update("insert into outpatient_clinical.emergency_checklist_template (tenant_id, code_type, items, updated_by, updated_at, version) values (?,?,?::jsonb,?,?,?)",
                t, x.code().db(), itemsJson(x.items()), x.updatedBy(), ts(x.updatedAt()), x.version());
    }

    @Override
    public boolean updateTemplate(String t, Template n, long expected) {
        return jdbc.update("update outpatient_clinical.emergency_checklist_template set items = ?::jsonb, updated_by = ?, updated_at = ?, version = ? where tenant_id = ? and code_type = ? and version = ?",
                itemsJson(n.items()), n.updatedBy(), ts(n.updatedAt()), n.version(), t, n.code().db(), expected) == 1;
    }

    @Override
    public void insert(String t, Header h, List<Item> items, Ack a) {
        jdbc.update("insert into outpatient_clinical.emergency_broadcast (tenant_id, " + COLS + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, h.id(), h.facilityId(), h.code().db(), h.title(), h.location(), h.wardId(),
                h.patientId(), h.notes(), h.status().db(), h.initiatedBy(), h.initiatedRole(), ts(h.initiatedAt()), h.resolvedBy(), ts(h.resolvedAt()), ts(h.updatedAt()), h.version());
        for (Item i : items) jdbc.update("insert into outpatient_clinical.emergency_broadcast_item (tenant_id, broadcast_id, item_id, position, label) values (?,?,?,?,?)", t, h.id(), i.id(), i.position(), i.label());
        addAck(t, h.id(), a);
    }

    @Override
    public Optional<Header> find(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from outpatient_clinical.emergency_broadcast where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcBroadcastRepository::header, t, id).stream().findFirst();
    }

    @Override
    public boolean update(String t, Header n, long expected) {
        return jdbc.update("update outpatient_clinical.emergency_broadcast set status = ?, resolved_by = ?, resolved_at = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                n.status().db(), n.resolvedBy(), ts(n.resolvedAt()), ts(n.updatedAt()), n.version(), t, n.id(), expected) == 1;
    }

    @Override
    public Page page(String t, Status status, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from outpatient_clinical.emergency_broadcast where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and false");
            else { sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append(")"); args.addAll(scope); }
        }
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                args.add(Timestamp.from(Instant.parse(c[0])));
                args.add(c[1]);
            } catch (RuntimeException e) { throw new Failure(Failure.Kind.INVALID, "invalid cursor"); }
            sql.append(" and (initiated_at, id) < (?, ?)");
        }
        sql.append(" order by initiated_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Header> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcBroadcastRepository::header, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Header last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.initiatedAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }

    @Override
    public List<Ack> acks(String t, String id) {
        return jdbc.query("select actor_id, role, acknowledged_at from outpatient_clinical.emergency_broadcast_ack where tenant_id = ? and broadcast_id = ? order by acknowledged_at, actor_id",
                (rs, n) -> new Ack(rs.getString("actor_id"), rs.getString("role"), ts(rs, "acknowledged_at")), t, id);
    }

    @Override
    public List<Item> items(String t, String id) {
        return jdbc.query("select item_id, position, label, checked, checked_by, checked_at from outpatient_clinical.emergency_broadcast_item where tenant_id = ? and broadcast_id = ? order by position",
                (rs, n) -> new Item(rs.getString("item_id"), rs.getInt("position"), rs.getString("label"), rs.getBoolean("checked"), rs.getString("checked_by"), ts(rs, "checked_at")), t, id);
    }

    @Override
    public boolean addAck(String t, String id, Ack a) {
        return jdbc.update("insert into outpatient_clinical.emergency_broadcast_ack (tenant_id, broadcast_id, actor_id, role, acknowledged_at) values (?,?,?,?,?) on conflict do nothing", t, id, a.actorId(), a.role(), ts(a.acknowledgedAt())) == 1;
    }

    @Override
    public boolean setItem(String t, String id, String itemId, boolean checked, String by, Instant at) {
        return jdbc.update("update outpatient_clinical.emergency_broadcast_item set checked = ?, checked_by = ?, checked_at = ? where tenant_id = ? and broadcast_id = ? and item_id = ?", checked, by, ts(at), t, id, itemId) == 1;
    }
}
