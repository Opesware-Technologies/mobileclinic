package com.opeshealth.research_ctms.infrastructure;

import com.opeshealth.research_ctms.application.CategoryExportRepository;
import com.opeshealth.research_ctms.domain.CategoryExports.PrivacyConfig;
import com.opeshealth.research_ctms.domain.CategoryExports.Status;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** JDBC adapter of the category export job engine. Tenant isolation is forced RLS; every statement also names the tenant. The payload column is only read by {@link #payload}. */
public class JdbcCategoryExportRepository implements CategoryExportRepository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String COLS = "id, export_category, domain, format, irb_protocol, intended_use, facility_ids, k_threshold, small_cell_threshold, max_rows, max_bytes, requested_by, requester_roles, requested_at, status, "
            + "started_at, finished_at, expires_at, cancelled_by, error_code, error_message, salt_key_version, record_count, source_record_count, removed_by_k_anonymity, filename, mime_type, checksum_sha256, byte_size, privacy_report, version";

    private final JdbcTemplate jdbc;

    public JdbcCategoryExportRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }

    private static String json(Object o) { return JSON.writeValueAsString(o); }

    private static List<String> strings(String s) {
        List<String> out = new ArrayList<>();
        JSON.readTree(s).forEach(n -> out.add(n.asString()));
        return List.copyOf(out);
    }

    private static Long longOrNull(ResultSet rs, String c) throws SQLException { long v = rs.getLong(c); return rs.wasNull() ? null : v; }

    private static JobRow row(ResultSet rs, int n) throws SQLException {
        int skv = rs.getInt("salt_key_version");
        Integer saltKeyVersion = rs.wasNull() ? null : skv;
        return new JobRow(rs.getString("id"), rs.getString("export_category"), rs.getString("domain"), rs.getString("format"), rs.getString("irb_protocol"), rs.getString("intended_use"), strings(rs.getString("facility_ids")),
                rs.getInt("k_threshold"), rs.getInt("small_cell_threshold"), rs.getInt("max_rows"), rs.getLong("max_bytes"), rs.getString("requested_by"), strings(rs.getString("requester_roles")), inst(rs.getTimestamp("requested_at")),
                Status.fromDb(rs.getString("status")), inst(rs.getTimestamp("started_at")), inst(rs.getTimestamp("finished_at")), inst(rs.getTimestamp("expires_at")), rs.getString("cancelled_by"), rs.getString("error_code"),
                rs.getString("error_message"), saltKeyVersion, longOrNull(rs, "record_count"), longOrNull(rs, "source_record_count"), longOrNull(rs, "removed_by_k_anonymity"), rs.getString("filename"), rs.getString("mime_type"),
                rs.getString("checksum_sha256"), longOrNull(rs, "byte_size"), rs.getString("privacy_report"), rs.getLong("version"));
    }

    @Override
    public Optional<PrivacyConfig> privacyConfig(String t) {
        return jdbc.query("select k_threshold, small_cell_threshold, max_rows, version from research_ctms.export_privacy_config where tenant_id = ?", (rs, i) -> {
            int mr = rs.getInt("max_rows");
            Integer maxRows = rs.wasNull() ? null : mr;
            return new PrivacyConfig(rs.getInt("k_threshold"), rs.getInt("small_cell_threshold"), maxRows, rs.getLong("version"));
        }, t).stream().findFirst();
    }

    @Override
    public boolean savePrivacyConfig(String t, PrivacyConfig c, Long expectedVersion, String actor, Instant at) {
        if (expectedVersion == null) {
            return jdbc.update("insert into research_ctms.export_privacy_config (tenant_id, k_threshold, small_cell_threshold, max_rows, updated_by, updated_at, version) values (?,?,?,?,?,?,1) on conflict (tenant_id) do nothing",
                    t, c.kThreshold(), c.smallCellThreshold(), c.maxRows(), actor, ts(at)) == 1;
        }
        return jdbc.update("update research_ctms.export_privacy_config set k_threshold = ?, small_cell_threshold = ?, max_rows = ?, updated_by = ?, updated_at = ?, version = version + 1 where tenant_id = ? and version = ?",
                c.kThreshold(), c.smallCellThreshold(), c.maxRows(), actor, ts(at), t, expectedVersion) == 1;
    }

    @Override
    public void insert(String t, JobRow j) {
        jdbc.update("insert into research_ctms.category_export_job (tenant_id, id, export_category, domain, format, irb_protocol, intended_use, facility_ids, k_threshold, small_cell_threshold, max_rows, max_bytes, requested_by, "
                        + "requester_roles, requested_at, status, version) values (?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?::jsonb,?,?,1)",
                t, j.id(), j.category(), j.domain(), j.format(), j.irbProtocol(), j.intendedUse(), json(j.facilityIds()), j.kThreshold(), j.smallCellThreshold(), j.maxRows(), j.maxBytes(), j.requestedBy(), json(j.requesterRoles()),
                ts(j.requestedAt()), j.status().db());
    }

    @Override
    public Optional<JobRow> find(String t, String id) {
        return jdbc.query("select " + COLS + " from research_ctms.category_export_job where tenant_id = ? and id = ?", JdbcCategoryExportRepository::row, t, id).stream().findFirst();
    }

    @Override
    public List<JobRow> list(String t, Instant beforeAt, String beforeId, int limit) {
        if (beforeAt == null) {
            return jdbc.query("select " + COLS + " from research_ctms.category_export_job where tenant_id = ? order by requested_at desc, id desc limit ?", JdbcCategoryExportRepository::row, t, limit);
        }
        return jdbc.query("select " + COLS + " from research_ctms.category_export_job where tenant_id = ? and (requested_at, id) < (?, ?) order by requested_at desc, id desc limit ?", JdbcCategoryExportRepository::row, t,
                ts(beforeAt), beforeId, limit);
    }

    @Override
    public List<JobRow> claimQueued(String t, int limit, Instant at) {
        return jdbc.query("update research_ctms.category_export_job set status = 'running', started_at = ?, version = version + 1 where tenant_id = ? and id in "
                + "(select id from research_ctms.category_export_job where tenant_id = ? and status = 'queued' order by requested_at, id limit ? for update skip locked) returning " + COLS,
                JdbcCategoryExportRepository::row, ts(at), t, t, limit);
    }

    @Override
    public boolean succeed(String t, String id, long v, Result r, Instant at) {
        return jdbc.update("update research_ctms.category_export_job set status = 'succeeded', finished_at = ?, expires_at = ?, salt_key_version = ?, record_count = ?, source_record_count = ?, removed_by_k_anonymity = ?, filename = ?, "
                        + "mime_type = ?, checksum_sha256 = ?, byte_size = ?, privacy_report = ?::jsonb, payload = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and status = 'running'",
                ts(at), ts(r.expiresAt()), r.saltKeyVersion(), r.recordCount(), r.sourceRecordCount(), r.removedByKAnonymity(), r.filename(), r.mimeType(), r.checksumSha256(), r.byteSize(), r.privacyReport(), r.payload(), t, id, v) == 1;
    }

    @Override
    public boolean fail(String t, String id, long v, String code, String message, Instant at) {
        return jdbc.update("update research_ctms.category_export_job set status = 'failed', finished_at = ?, error_code = ?, error_message = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and status in ('queued', 'running')",
                ts(at), code, message, t, id, v) == 1;
    }

    @Override
    public boolean cancel(String t, String id, long v, String actor, Instant at) {
        return jdbc.update("update research_ctms.category_export_job set status = 'cancelled', finished_at = ?, cancelled_by = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and status in ('queued', 'running')",
                ts(at), actor, t, id, v) == 1;
    }

    @Override
    public int expireDue(String t, Instant now, int limit) {
        return jdbc.update("update research_ctms.category_export_job set status = 'expired', payload = null, version = version + 1 where tenant_id = ? and id in "
                + "(select id from research_ctms.category_export_job where tenant_id = ? and status = 'succeeded' and expires_at <= ? limit ? for update skip locked)", t, t, ts(now), limit);
    }

    @Override
    public Optional<String> payload(String t, String id) {
        return jdbc.query("select payload from research_ctms.category_export_job where tenant_id = ? and id = ? and status = 'succeeded' and payload is not null", (rs, i) -> rs.getString(1), t, id).stream().findFirst();
    }
}
