package com.opeshealth.registers.infrastructure;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.registers.application.RegistersRepository;
import com.opeshealth.registers.domain.Registers.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

public class JdbcRegistersRepository implements RegistersRepository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String COLS = "id, module, form_key, facility_id, title, subject_ref, data::text as data, status, created_by_actor, created_at, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcRegistersRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static String json(Map<String, Object> m) {
        try { return JSON.writeValueAsString(m); } catch (Exception e) { throw new IllegalArgumentException("data is not serialisable"); }
    }

    private static RegisterRecord map(ResultSet rs, int n) throws SQLException {
        Map<String, Object> data;
        try { data = JSON.readValue(rs.getString("data"), new TypeReference<Map<String, Object>>() {}); } catch (Exception e) { throw new SQLException("bad stored data", e); }
        return new RegisterRecord(rs.getString("id"), rs.getString("module"), rs.getString("form_key"), rs.getString("facility_id"), rs.getString("title"), rs.getString("subject_ref"), data, rs.getString("status"),
                rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    private static CatalogueEntry entry(ResultSet rs, int n) throws SQLException {
        return new CatalogueEntry(rs.getString("id"), rs.getString("module"), rs.getString("catalogue_key"), rs.getString("code"), rs.getString("label_en"), rs.getString("label_fr"), rs.getBoolean("active"),
                rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant());
    }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    private <T> Page<T> page(StringBuilder sql, List<Object> args, String cursor, int limit, RowMapper<T> m, Function<T, String> id, Function<T, Instant> at) {
        if (cursor != null && !cursor.isBlank()) {
            String[] c;
            try { c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2); args.add(Timestamp.from(Instant.parse(c[0]))); args.add(c[1]); }
            catch (RuntimeException e) { throw new IllegalArgumentException("invalid cursor"); }
            sql.append(" and (created_at, id) < (?, ?)");
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<T> rows = new ArrayList<>(jdbc.query(sql.toString(), m, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            T last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((at.apply(last) + "|" + id.apply(last)).getBytes());
        }
        return new Page<>(rows, next);
    }

    @Override
    public void insert(String t, RegisterRecord r) {
        jdbc.update("insert into governance.register_record (tenant_id, id, module, form_key, facility_id, title, subject_ref, data, status, created_by_actor, created_at, updated_at, version) values (?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?)",
                t, r.id(), r.module(), r.formKey(), r.facilityId(), r.title(), r.subjectRef(), json(r.data()), r.status(), r.createdBy(), Timestamp.from(r.createdAt()), Timestamp.from(r.updatedAt()), r.version());
    }

    @Override
    public Optional<RegisterRecord> find(String t, String module, String id, boolean lock) {
        return jdbc.query("select " + COLS + " from governance.register_record where tenant_id = ? and module = ? and id = ?" + (lock ? " for update" : ""), JdbcRegistersRepository::map, t, module, id).stream().findFirst();
    }

    @Override
    public boolean save(String t, RegisterRecord b, RegisterRecord a) {
        return jdbc.update("update governance.register_record set title = ?, data = ?::jsonb, status = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                a.title(), json(a.data()), a.status(), Timestamp.from(a.updatedAt()), a.version(), t, a.id(), b.version()) == 1;
    }

    @Override
    public Page<RegisterRecord> list(String t, String module, String formKey, String status, Set<String> fs, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from governance.register_record where tenant_id = ? and module = ?");
        List<Object> args = new ArrayList<>(List.of(t, module));
        if (formKey != null) { sql.append(" and form_key = ?"); args.add(formKey); }
        if (status != null) { sql.append(" and status = ?"); args.add(status); }
        scope(sql, args, fs);
        return page(sql, args, cursor, limit, JdbcRegistersRepository::map, RegisterRecord::id, RegisterRecord::createdAt);
    }

    @Override
    public List<Count> counts(String t, String module, Set<String> fs) {
        StringBuilder sql = new StringBuilder("select form_key, status, count(*) as n from governance.register_record where tenant_id = ? and module = ?");
        List<Object> args = new ArrayList<>(List.of(t, module));
        scope(sql, args, fs);
        sql.append(" group by form_key, status order by form_key, status");
        return jdbc.query(sql.toString(), (rs, i) -> new Count(rs.getString("form_key"), rs.getString("status"), rs.getLong("n")), args.toArray());
    }

    @Override
    public boolean catalogueExists(String t, String module, String key, String code) {
        return jdbc.queryForObject("select count(*) from governance.register_catalogue_entry where tenant_id = ? and module = ? and catalogue_key = ? and lower(code) = lower(?)", Integer.class, t, module, key, code) > 0;
    }

    @Override
    public void insertCatalogue(String t, CatalogueEntry e) {
        jdbc.update("insert into governance.register_catalogue_entry (tenant_id, id, module, catalogue_key, code, label_en, label_fr, active, created_by_actor, created_at) values (?,?,?,?,?,?,?,?,?,?)",
                t, e.id(), e.module(), e.catalogueKey(), e.code(), e.labelEn(), e.labelFr(), e.active(), e.createdBy(), Timestamp.from(e.createdAt()));
    }

    @Override
    public Optional<CatalogueEntry> findCatalogue(String t, String module, String id) {
        return jdbc.query("select * from governance.register_catalogue_entry where tenant_id = ? and module = ? and id = ?", JdbcRegistersRepository::entry, t, module, id).stream().findFirst();
    }

    @Override
    public Page<CatalogueEntry> catalogue(String t, String module, String key, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select * from governance.register_catalogue_entry where tenant_id = ? and module = ?");
        List<Object> args = new ArrayList<>(List.of(t, module));
        if (key != null) { sql.append(" and catalogue_key = ?"); args.add(key); }
        return page(sql, args, cursor, limit, JdbcRegistersRepository::entry, CatalogueEntry::id, CatalogueEntry::createdAt);
    }
}
