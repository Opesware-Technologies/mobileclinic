package com.opeshealth.revenue_cycle.infrastructure;

import com.opeshealth.revenue_cycle.application.CatalogueRepository;
import com.opeshealth.revenue_cycle.domain.Catalogue.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcCatalogueRepository implements CatalogueRepository {
    private static final String COLS = "id, kind, code, name, tariff_code, active, created_by_actor, created_at, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcCatalogueRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Item item(ResultSet rs, int n) throws SQLException {
        return new Item(rs.getString("id"), Kind.fromDb(rs.getString("kind")), rs.getString("code"), rs.getString("name"), rs.getString("tariff_code"), rs.getBoolean("active"), rs.getString("created_by_actor"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public void insert(String t, Item i) {
        jdbc.update("insert into revenue_cycle.catalogue_item (tenant_id, " + COLS + ") values (?,?,?,?,?,?,?,?,?,?,?)", t, i.id(), i.kind().db(), i.code(), i.name(), i.tariffCode(), i.active(), i.createdByActor(),
                Timestamp.from(i.createdAt()), Timestamp.from(i.updatedAt()), i.version());
    }

    @Override
    public Optional<Item> find(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from revenue_cycle.catalogue_item where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcCatalogueRepository::item, t, id).stream().findFirst();
    }

    @Override
    public Optional<Item> findByCode(String t, Kind kind, String code, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from revenue_cycle.catalogue_item where tenant_id = ? and kind = ? and lower(code) = lower(?)" + (forUpdate ? " for update" : ""), JdbcCatalogueRepository::item, t, kind.db(), code).stream().findFirst();
    }

    @Override
    public Optional<Item> findActiveByRef(String t, Kind kind, String ref) {
        if (ref == null || ref.isBlank()) return Optional.empty();
        return jdbc.query("select " + COLS + " from revenue_cycle.catalogue_item where tenant_id = ? and kind = ? and active and (lower(code) = lower(?) or lower(name) = lower(?)) order by (lower(code) = lower(?)) desc, id limit 1",
                JdbcCatalogueRepository::item, t, kind.db(), ref.trim(), ref.trim(), ref.trim()).stream().findFirst();
    }

    @Override
    public boolean save(String t, Item before, Item a) {
        return jdbc.update("update revenue_cycle.catalogue_item set name = ?, tariff_code = ?, active = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?", a.name(), a.tariffCode(), a.active(),
                Timestamp.from(a.updatedAt()), a.version(), t, a.id(), before.version()) > 0;
    }

    @Override
    public Page<Item> list(String t, Kind kind, Boolean active, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from revenue_cycle.catalogue_item where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (kind != null) { sql.append(" and kind = ?"); args.add(kind.db()); }
        if (active != null) { sql.append(" and active = ?"); args.add(active); }
        if (cursor != null && !cursor.isBlank()) { sql.append(" and id > ?"); args.add(cursor); }
        sql.append(" order by id limit ?");
        args.add(limit + 1);
        List<Item> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcCatalogueRepository::item, args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); next = rows.get(rows.size() - 1).id(); }
        return new Page<>(rows, next);
    }
}
