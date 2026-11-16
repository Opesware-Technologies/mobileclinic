package com.opeshealth.public_health.infrastructure;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.public_health.application.StdRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

public class JdbcStdRepository implements StdRepository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String COLS = "id, module, kind, facility_id, subject_ref, parent_id, code, event_date, iso_year, iso_week, classification, status, data::text as data, created_by_actor, created_at, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcStdRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static String json(Object m) {
        try { return JSON.writeValueAsString(m); } catch (Exception e) { throw new IllegalArgumentException("data is not serialisable"); }
    }

    private static Map<String, Object> parse(String s) throws SQLException {
        try { return JSON.readValue(s, new TypeReference<Map<String, Object>>() {}); } catch (Exception e) { throw new SQLException("bad stored data", e); }
    }

    private static Rec map(ResultSet rs, int n) throws SQLException {
        return new Rec(rs.getString("id"), rs.getString("module"), rs.getString("kind"), rs.getString("facility_id"), rs.getString("subject_ref"), rs.getString("parent_id"), rs.getString("code"),
                rs.getDate("event_date").toLocalDate(), rs.getInt("iso_year"), rs.getInt("iso_week"), rs.getString("classification"), rs.getString("status"), parse(rs.getString("data")),
                rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    private static void filter(StringBuilder sql, List<Object> args, Filter f) {
        if (f.code() != null) { sql.append(" and code = ?"); args.add(f.code()); }
        if (f.classification() != null) { sql.append(" and classification = ?"); args.add(f.classification()); }
        if (f.status() != null) { sql.append(" and status = ?"); args.add(f.status()); }
        if (f.parentId() != null) { sql.append(" and parent_id = ?"); args.add(f.parentId()); }
        if (f.subjectRef() != null) { sql.append(" and subject_ref = ?"); args.add(f.subjectRef()); }
        if (f.from() != null) { sql.append(" and event_date >= ?"); args.add(java.sql.Date.valueOf(f.from())); }
        if (f.to() != null) { sql.append(" and event_date <= ?"); args.add(java.sql.Date.valueOf(f.to())); }
        if (f.isoYear() != null) { sql.append(" and iso_year = ?"); args.add(f.isoYear()); }
        if (f.isoWeek() != null) { sql.append(" and iso_week = ?"); args.add(f.isoWeek()); }
    }

    @Override
    public void insert(String t, Rec r) {
        jdbc.update("insert into public_health.phs_record (tenant_id, id, module, kind, facility_id, subject_ref, parent_id, code, event_date, iso_year, iso_week, classification, status, data, created_by_actor, created_at, updated_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?)",
                t, r.id(), r.module(), r.kind(), r.facilityId(), r.subjectRef(), r.parentId(), r.code(), java.sql.Date.valueOf(r.eventDate()), r.isoYear(), r.isoWeek(), r.classification(), r.status(), json(r.data()),
                r.createdBy(), Timestamp.from(r.createdAt()), Timestamp.from(r.updatedAt()), r.version());
    }

    @Override
    public Optional<Rec> find(String t, String module, String kind, String id, boolean lock) {
        return jdbc.query("select " + COLS + " from public_health.phs_record where tenant_id = ? and module = ? and kind = ? and id = ?" + (lock ? " for update" : ""), JdbcStdRepository::map, t, module, kind, id).stream().findFirst();
    }

    @Override
    public boolean save(String t, Rec b, Rec a) {
        return jdbc.update("update public_health.phs_record set code = ?, event_date = ?, iso_year = ?, iso_week = ?, classification = ?, status = ?, data = ?::jsonb, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                a.code(), java.sql.Date.valueOf(a.eventDate()), a.isoYear(), a.isoWeek(), a.classification(), a.status(), json(a.data()), Timestamp.from(a.updatedAt()), a.version(), t, a.id(), b.version()) == 1;
    }

    @Override
    public Page<Rec> list(String t, String module, String kind, Filter f, Set<String> fs, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from public_health.phs_record where tenant_id = ? and module = ? and kind = ?");
        List<Object> args = new ArrayList<>(List.of(t, module, kind));
        filter(sql, args, f);
        scope(sql, args, fs);
        if (cursor != null && !cursor.isBlank()) {
            try { String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2); args.add(Timestamp.from(Instant.parse(c[0]))); args.add(c[1]); }
            catch (RuntimeException e) { throw new IllegalArgumentException("invalid cursor"); }
            sql.append(" and (created_at, id) < (?, ?)");
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Rec> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcStdRepository::map, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Rec last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        return new Page<>(rows, next);
    }

    @Override
    public List<Rec> scan(String t, String module, String kind, Filter f, Set<String> fs, int max) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from public_health.phs_record where tenant_id = ? and module = ? and kind = ?");
        List<Object> args = new ArrayList<>(List.of(t, module, kind));
        filter(sql, args, f);
        scope(sql, args, fs);
        sql.append(" order by event_date, id limit ?");
        args.add(max);
        return jdbc.query(sql.toString(), JdbcStdRepository::map, args.toArray());
    }

    @Override
    public long count(String t, String module, String kind, String code, LocalDate from, LocalDate to, Set<String> fs) {
        StringBuilder sql = new StringBuilder("select count(*) from public_health.phs_record where tenant_id = ? and module = ? and kind = ? and code = ? and event_date between ? and ?");
        List<Object> args = new ArrayList<>(List.of(t, module, kind, code, java.sql.Date.valueOf(from), java.sql.Date.valueOf(to)));
        scope(sql, args, fs);
        Long n = jdbc.queryForObject(sql.toString(), Long.class, args.toArray());
        return n == null ? 0 : n;
    }

    @Override
    public List<Balance> stockBalance(String t, Set<String> fs) {
        StringBuilder sql = new StringBuilder("select code, data->>'lotNumber' as lot, data->>'expiryDate' as exp, "
                + "sum(case when classification in ('received','returned','adjustment_in') then (data->>'quantityDoses')::bigint else -(data->>'quantityDoses')::bigint end) as bal, "
                + "sum(case when classification = 'wastage' then (data->>'quantityDoses')::bigint else 0 end) as waste "
                + "from public_health.phs_record where tenant_id = ? and module = 'immunisation_cold_chain' and kind = 'vaccine_stock_log'");
        List<Object> args = new ArrayList<>(List.of(t));
        scope(sql, args, fs);
        sql.append(" group by code, data->>'lotNumber', data->>'expiryDate' order by code, data->>'expiryDate', data->>'lotNumber'");
        return jdbc.query(sql.toString(), (rs, i) -> new Balance(rs.getString("code"), rs.getString("lot"), rs.getString("exp"), rs.getLong("bal"), rs.getLong("waste")), args.toArray());
    }

    @Override
    public Optional<Cfg> config(String t, String module, String key) {
        return jdbc.query("select value::text as v, version from public_health.phs_config where tenant_id = ? and module = ? and config_key = ?", (rs, i) -> new Cfg(parse(rs.getString("v")), rs.getLong("version")), t, module, key).stream().findFirst();
    }

    @Override
    public boolean putConfig(String t, String module, String key, Map<String, Object> value, long expected, String actor, Instant at) {
        if (expected == 0) {
            try {
                return jdbc.update("insert into public_health.phs_config (tenant_id, module, config_key, value, updated_by_actor, updated_at, version) values (?,?,?,?::jsonb,?,?,1)", t, module, key, json(value), actor, Timestamp.from(at)) == 1;
            } catch (DuplicateKeyException e) { return false; }
        }
        return jdbc.update("update public_health.phs_config set value = ?::jsonb, updated_by_actor = ?, updated_at = ?, version = version + 1 where tenant_id = ? and module = ? and config_key = ? and version = ?",
                json(value), actor, Timestamp.from(at), t, module, key, expected) == 1;
    }
}
