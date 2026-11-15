package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.DosingService.MapEntry;
import com.opeshealth.orders_medication.application.DosingService.MapPage;
import com.opeshealth.orders_medication.application.DosingService.MapRepository;
import com.opeshealth.orders_medication.domain.DosingSuggestions.Regimen;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JDBC adapter of orders_medication.drug_regimen_map (RLS by the surrounding tenant transaction; tenant also in every predicate). */
public class JdbcRegimenMapRepository implements MapRepository {
    private static final RowMapper<MapEntry> ROW = (rs, n) -> new MapEntry(rs.getString("drug_id"), Regimen.valueOf(rs.getString("regimen")), rs.getString("signoff_reference"),
            rs.getString("updated_by"), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    private final JdbcTemplate jdbc;

    public JdbcRegimenMapRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<MapEntry> find(String tenantId, String drugId) {
        return jdbc.query("select * from orders_medication.drug_regimen_map where tenant_id = ? and drug_id = ?", ROW, tenantId, drugId).stream().findFirst();
    }

    @Override
    public MapPage list(String tenantId, String cursor, int limit) {
        List<Object> args = new ArrayList<>(List.of(tenantId));
        String where = "where tenant_id = ?";
        if (cursor != null && !cursor.isBlank()) { where += " and drug_id > ?"; args.add(cursor); }
        args.add(limit + 1);
        List<MapEntry> rows = jdbc.query("select * from orders_medication.drug_regimen_map " + where + " order by drug_id limit ?", ROW, args.toArray());
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); next = rows.get(rows.size() - 1).drugId(); }
        return new MapPage(rows, next);
    }

    @Override
    public boolean save(String tenantId, MapEntry e, long expectedVersion) {
        if (expectedVersion == 0) {
            return jdbc.update("insert into orders_medication.drug_regimen_map (tenant_id, drug_id, regimen, signoff_reference, updated_by, updated_at, version) values (?,?,?,?,?,?,?) on conflict do nothing",
                    tenantId, e.drugId(), e.regimen().name(), e.signoffReference(), e.updatedBy(), Timestamp.from(e.updatedAt()), e.version()) == 1;
        }
        return jdbc.update("update orders_medication.drug_regimen_map set regimen = ?, signoff_reference = ?, updated_by = ?, updated_at = ?, version = ? where tenant_id = ? and drug_id = ? and version = ?",
                e.regimen().name(), e.signoffReference(), e.updatedBy(), Timestamp.from(e.updatedAt()), e.version(), tenantId, e.drugId(), expectedVersion) == 1;
    }
}
