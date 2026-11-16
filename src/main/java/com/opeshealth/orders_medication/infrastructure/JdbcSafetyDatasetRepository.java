package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.MedicationSafetyService.DatasetMeta;
import com.opeshealth.orders_medication.application.MedicationSafetyService.Repository;
import com.opeshealth.orders_medication.application.MedicationSafetyService.StoredDataset;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JDBC adapter of orders_medication.safety_dataset (RLS by the surrounding tenant transaction; tenant also in every predicate). */
public class JdbcSafetyDatasetRepository implements Repository {
    private static final RowMapper<DatasetMeta> META = (rs, n) -> new DatasetMeta(rs.getString("id"), rs.getInt("version"), rs.getString("source"), rs.getString("source_version"),
            rs.getString("licence"), rs.getInt("entry_count"), rs.getBoolean("active"), rs.getString("imported_by"), rs.getTimestamp("imported_at").toInstant(), rs.getString("content_sha256"));
    private static final RowMapper<StoredDataset> FULL = (rs, n) -> new StoredDataset(META.mapRow(rs, n), rs.getString("idempotency_key"), rs.getString("content"));
    private final JdbcTemplate jdbc;

    public JdbcSafetyDatasetRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public void lockTenant(String t) { jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "safety_dataset:" + t); }
    @Override public Optional<StoredDataset> findByKey(String t, String key) {
        return jdbc.query("select * from orders_medication.safety_dataset where tenant_id = ? and idempotency_key = ?", FULL, t, key).stream().findFirst();
    }
    @Override public Optional<StoredDataset> findActive(String t) {
        return jdbc.query("select * from orders_medication.safety_dataset where tenant_id = ? and active", FULL, t).stream().findFirst();
    }
    @Override public int maxVersion(String t) {
        Integer v = jdbc.queryForObject("select coalesce(max(version), 0) from orders_medication.safety_dataset where tenant_id = ?", Integer.class, t);
        return v == null ? 0 : v;
    }
    @Override public void deactivateAll(String t) { jdbc.update("update orders_medication.safety_dataset set active = false where tenant_id = ? and active", t); }
    @Override public void insert(String t, StoredDataset d) {
        var m = d.meta();
        jdbc.update("insert into orders_medication.safety_dataset (tenant_id, id, version, source, source_version, licence, content, content_sha256, entry_count, idempotency_key, active, imported_by, imported_at) values (?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?)",
                t, m.id(), m.version(), m.source(), m.sourceVersion(), m.licence(), d.content(), m.contentSha256(), m.entryCount(), d.idempotencyKey(), m.active(), m.importedBy(), Timestamp.from(m.importedAt()));
    }
    @Override public List<DatasetMeta> list(String t, int limit) {
        return jdbc.query("select * from orders_medication.safety_dataset where tenant_id = ? order by version desc limit ?", META, t, limit);
    }
}
