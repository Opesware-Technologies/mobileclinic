package com.opeshealth.hospital_operations.infrastructure;

import com.opeshealth.hospital_operations.application.RegisterRepository;
import com.opeshealth.hospital_operations.domain.Registers.CatalogueItem;
import com.opeshealth.hospital_operations.domain.Registers.FieldDef;
import com.opeshealth.hospital_operations.domain.Registers.RegisterRecord;
import com.opeshealth.hospital_operations.domain.Registers.StatusEvent;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

public class JdbcRegisterRepository implements RegisterRepository {
    private static final String ITEM_COLS = "id, module, code, name, active, flow::text as flow, fields::text as fields, min_value, max_value, requires_release_check, created_by_actor, created_at, updated_at, version";
    private static final String REC_COLS = "id, facility_id, module, kind, status, title, subject_ref, occurred_at, quantity, unit, payload::text as payload, flagged, linked_record_id, created_by_actor, created_at, updated_at, version";
    private final JdbcTemplate jdbc;
    private final JsonMapper mapper;

    public JdbcRegisterRepository(JdbcTemplate jdbc, JsonMapper mapper) { this.jdbc = jdbc; this.mapper = mapper; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private CatalogueItem item(ResultSet rs, int n) throws SQLException {
        List<String> flow = mapper.readValue(rs.getString("flow"), new TypeReference<List<String>>() {});
        List<FieldDef> fields = new ArrayList<>();
        mapper.readTree(rs.getString("fields")).forEach(f -> {
            List<String> choices = new ArrayList<>();
            f.path("choices").forEach(c -> choices.add(c.asString()));
            fields.add(new FieldDef(f.path("name").asString(), f.path("type").asString(), f.path("required").asBoolean(false), choices));
        });
        return new CatalogueItem(rs.getString("id"), rs.getString("module"), rs.getString("code"), rs.getString("name"), rs.getBoolean("active"), flow, fields, rs.getBigDecimal("min_value"), rs.getBigDecimal("max_value"),
                rs.getBoolean("requires_release_check"), rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    private RegisterRecord rec(ResultSet rs, int n) throws SQLException {
        Map<String, Object> payload = mapper.readValue(rs.getString("payload"), new TypeReference<LinkedHashMap<String, Object>>() {});
        return new RegisterRecord(rs.getString("id"), rs.getString("facility_id"), rs.getString("module"), rs.getString("kind"), rs.getString("status"), rs.getString("title"), rs.getString("subject_ref"),
                rs.getTimestamp("occurred_at").toInstant(), rs.getBigDecimal("quantity"), rs.getString("unit"), payload, rs.getBoolean("flagged"), rs.getString("linked_record_id"), rs.getString("created_by_actor"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    private static StatusEvent event(ResultSet rs, int n) throws SQLException {
        return new StatusEvent(rs.getString("id"), rs.getString("record_id"), rs.getString("from_status"), rs.getString("to_status"), rs.getTimestamp("at").toInstant(), rs.getString("actor"), rs.getString("note"));
    }

    // ---- catalogue --------------------------------------------------------------------------------------------------------
    @Override
    public void insertItem(String t, CatalogueItem i) {
        jdbc.update("insert into hospital_operations.register_record_type (tenant_id, id, module, code, name, active, flow, fields, min_value, max_value, requires_release_check, created_by_actor, created_at, updated_at, version) "
                        + "values (?,?,?,?,?,?,?::jsonb,?::jsonb,?,?,?,?,?,?,?)",
                t, i.id(), i.module(), i.code(), i.name(), i.active(), mapper.writeValueAsString(i.flow()), mapper.writeValueAsString(i.fields()), i.minValue(), i.maxValue(), i.requiresReleaseCheck(),
                i.createdByActor(), ts(i.createdAt()), ts(i.updatedAt()), i.version());
    }

    @Override
    public Optional<CatalogueItem> findItem(String t, String module, String id, boolean forUpdate) {
        return jdbc.query("select " + ITEM_COLS + " from hospital_operations.register_record_type where tenant_id = ? and module = ? and id = ?" + (forUpdate ? " for update" : ""), this::item, t, module, id).stream().findFirst();
    }

    @Override
    public Optional<CatalogueItem> findItemByCode(String t, String module, String code, boolean forUpdate) {
        return jdbc.query("select " + ITEM_COLS + " from hospital_operations.register_record_type where tenant_id = ? and module = ? and code = ?" + (forUpdate ? " for update" : ""), this::item, t, module, code).stream().findFirst();
    }

    @Override
    public boolean saveItem(String t, CatalogueItem b, CatalogueItem a) {
        return jdbc.update("update hospital_operations.register_record_type set name = ?, active = ?, flow = ?::jsonb, fields = ?::jsonb, min_value = ?, max_value = ?, requires_release_check = ?, updated_at = ?, version = version + 1 "
                        + "where tenant_id = ? and id = ? and version = ?",
                a.name(), a.active(), mapper.writeValueAsString(a.flow()), mapper.writeValueAsString(a.fields()), a.minValue(), a.maxValue(), a.requiresReleaseCheck(), ts(a.updatedAt()), t, b.id(), b.version()) == 1;
    }

    @Override
    public Page<CatalogueItem> items(String t, String module, Boolean active, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + ITEM_COLS + " from hospital_operations.register_record_type where tenant_id = ? and module = ?");
        List<Object> args = new ArrayList<>(List.of(t, module));
        if (active != null) { sql.append(" and active = ?"); args.add(active); }
        cursor(sql, args, cursor, "created_at");
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        return page(new ArrayList<>(jdbc.query(sql.toString(), this::item, args.toArray())), limit, CatalogueItem::createdAt, CatalogueItem::id);
    }

    @Override
    public boolean recordsExistOfKind(String t, String module, String kind) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from hospital_operations.register_record where tenant_id = ? and module = ? and kind = ?)", Boolean.class, t, module, kind));
    }

    // ---- records ----------------------------------------------------------------------------------------------------------
    @Override
    public void insertRecord(String t, RegisterRecord r) {
        jdbc.update("insert into hospital_operations.register_record (tenant_id, id, facility_id, module, kind, status, title, subject_ref, occurred_at, quantity, unit, payload, flagged, linked_record_id, created_by_actor, created_at, updated_at, version) "
                        + "values (?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?)",
                t, r.id(), r.facilityId(), r.module(), r.kind(), r.status(), r.title(), r.subjectRef(), ts(r.occurredAt()), r.quantity(), r.unit(), mapper.writeValueAsString(r.payload()), r.flagged(), r.linkedRecordId(),
                r.createdByActor(), ts(r.createdAt()), ts(r.updatedAt()), r.version());
    }

    @Override
    public Optional<RegisterRecord> findRecord(String t, String module, String id, boolean forUpdate) {
        return jdbc.query("select " + REC_COLS + " from hospital_operations.register_record where tenant_id = ? and module = ? and id = ?" + (forUpdate ? " for update" : ""), this::rec, t, module, id).stream().findFirst();
    }

    @Override
    public boolean saveRecord(String t, RegisterRecord b, RegisterRecord a) {
        return jdbc.update("update hospital_operations.register_record set status = ?, title = ?, subject_ref = ?, occurred_at = ?, quantity = ?, unit = ?, payload = ?::jsonb, flagged = ?, updated_at = ?, version = version + 1 "
                        + "where tenant_id = ? and id = ? and version = ?",
                a.status(), a.title(), a.subjectRef(), ts(a.occurredAt()), a.quantity(), a.unit(), mapper.writeValueAsString(a.payload()), a.flagged(), ts(a.updatedAt()), t, b.id(), b.version()) == 1;
    }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    @Override
    public Page<RegisterRecord> records(String t, String module, String kind, String status, Boolean flagged, Instant from, Instant to, String subjectRef, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + REC_COLS + " from hospital_operations.register_record where tenant_id = ? and module = ?");
        List<Object> args = new ArrayList<>(List.of(t, module));
        if (kind != null) { sql.append(" and kind = ?"); args.add(kind); }
        if (status != null) { sql.append(" and status = ?"); args.add(status); }
        if (flagged != null) { sql.append(" and flagged = ?"); args.add(flagged); }
        if (from != null) { sql.append(" and occurred_at >= ?"); args.add(ts(from)); }
        if (to != null) { sql.append(" and occurred_at < ?"); args.add(ts(to)); }
        if (subjectRef != null) { sql.append(" and subject_ref = ?"); args.add(subjectRef); }
        scope(sql, args, facilityScope);
        cursor(sql, args, cursor, "occurred_at");
        sql.append(" order by occurred_at desc, id desc limit ?");
        args.add(limit + 1);
        return page(new ArrayList<>(jdbc.query(sql.toString(), this::rec, args.toArray())), limit, RegisterRecord::occurredAt, RegisterRecord::id);
    }

    // ---- history and reports ----------------------------------------------------------------------------------------------
    @Override
    public void insertEvent(String t, String module, StatusEvent e) {
        jdbc.update("insert into hospital_operations.register_status_event (tenant_id, id, record_id, module, from_status, to_status, at, actor, note) values (?,?,?,?,?,?,?,?,?)",
                t, e.id(), e.recordId(), module, e.fromStatus(), e.toStatus(), ts(e.at()), e.actor(), e.note());
    }

    @Override
    public List<StatusEvent> history(String t, String recordId) {
        return jdbc.query("select id, record_id, from_status, to_status, at, actor, note from hospital_operations.register_status_event where tenant_id = ? and record_id = ? order by at, id", JdbcRegisterRepository::event, t, recordId);
    }

    @Override
    public Map<String, List<StatusEvent>> historyOf(String t, List<String> ids) {
        Map<String, List<StatusEvent>> out = new LinkedHashMap<>();
        if (ids.isEmpty()) return out;
        String in = String.join(",", Collections.nCopies(ids.size(), "?"));
        List<Object> args = new ArrayList<>();
        args.add(t);
        args.addAll(ids);
        jdbc.query("select id, record_id, from_status, to_status, at, actor, note from hospital_operations.register_status_event where tenant_id = ? and record_id in (" + in + ") order by at, id", JdbcRegisterRepository::event, args.toArray())
                .forEach(e -> out.computeIfAbsent(e.recordId(), k -> new ArrayList<>()).add(e));
        return out;
    }

    @Override
    public List<SummaryRow> summary(String t, String module, Instant from, Instant to, Set<String> facilityScope) {
        StringBuilder sql = new StringBuilder("select kind, status, unit, count(*) as n, sum(quantity) as total, count(*) filter (where flagged) as flagged_n from hospital_operations.register_record where tenant_id = ? and module = ?");
        List<Object> args = new ArrayList<>(List.of(t, module));
        if (from != null) { sql.append(" and occurred_at >= ?"); args.add(ts(from)); }
        if (to != null) { sql.append(" and occurred_at < ?"); args.add(ts(to)); }
        scope(sql, args, facilityScope);
        sql.append(" group by kind, status, unit order by kind, status, unit nulls first");
        return jdbc.query(sql.toString(), (rs, n) -> new SummaryRow(rs.getString("kind"), rs.getString("status"), rs.getString("unit"), rs.getLong("n"), (BigDecimal) rs.getBigDecimal("total"), rs.getLong("flagged_n")), args.toArray());
    }

    // ---- paging -----------------------------------------------------------------------------------------------------------
    private static void cursor(StringBuilder sql, List<Object> args, String cursor, String column) {
        if (cursor == null || cursor.isBlank()) return;
        try {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (").append(column).append(", id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        } catch (RuntimeException e) {
            throw new com.opeshealth.hospital_operations.application.OperationsException(com.opeshealth.hospital_operations.application.OperationsException.Kind.INVALID, "invalid cursor");
        }
    }

    private static <T> Page<T> page(List<T> rows, int limit, java.util.function.Function<T, Instant> at, java.util.function.Function<T, String> id) {
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            T last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((at.apply(last) + "|" + id.apply(last)).getBytes());
        }
        return new Page<>(rows, next);
    }
}
