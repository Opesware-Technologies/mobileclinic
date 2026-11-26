package com.opeshealth.patient_access.infrastructure.mobile;

import com.opeshealth.patient_access.application.mobile.HealthIdTagRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcHealthIdTagRepository implements HealthIdTagRepository {
    private static final String COLS = "id, health_id_ref, key_id, patient_id, facility_id, issued_by, issued_at, expires_at, revoked_at, revoked_by, revoke_reason, version";
    private final JdbcTemplate jdbc;

    public JdbcHealthIdTagRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant at(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }

    private static Tag map(ResultSet rs, int n) throws SQLException {
        return new Tag(rs.getString("id"), rs.getString("health_id_ref"), rs.getString("key_id"), rs.getString("patient_id"), rs.getString("facility_id"), rs.getString("issued_by"),
                at(rs, "issued_at"), at(rs, "expires_at"), at(rs, "revoked_at"), rs.getString("revoked_by"), rs.getString("revoke_reason"), rs.getLong("version"));
    }

    @Override
    public Optional<Tag> find(String t, String id) {
        return jdbc.query("select " + COLS + " from patient_access.health_id_tag where tenant_id = ? and id = ?", JdbcHealthIdTagRepository::map, t, id).stream().findFirst();
    }

    @Override
    public Optional<Tag> findByRef(String t, String ref) {
        return jdbc.query("select " + COLS + " from patient_access.health_id_tag where tenant_id = ? and health_id_ref = ?", JdbcHealthIdTagRepository::map, t, ref).stream().findFirst();
    }

    @Override
    public void insert(String t, Tag x) {
        jdbc.update("insert into patient_access.health_id_tag (tenant_id, id, health_id_ref, key_id, patient_id, facility_id, issued_by, issued_at, expires_at, version) values (?,?,?,?,?,?,?,?,?,1)",
                t, x.id(), x.healthIdRef(), x.keyId(), x.patientId(), x.facilityId(), x.issuedBy(), Timestamp.from(x.issuedAt()), x.expiresAt() == null ? null : Timestamp.from(x.expiresAt()));
    }

    @Override
    public int revokeActive(String t, String patientId, String actor, Instant at) {
        return jdbc.update("update patient_access.health_id_tag set revoked_at = ?, revoked_by = ?, revoke_reason = 'replaced', version = version + 1 where tenant_id = ? and patient_id = ? and revoked_at is null",
                Timestamp.from(at), actor, t, patientId);
    }

    @Override
    public boolean revoke(String t, String id, String actor, Instant at, String reason, long v) {
        return jdbc.update("update patient_access.health_id_tag set revoked_at = ?, revoked_by = ?, revoke_reason = ?, version = version + 1 where tenant_id = ? and id = ? and revoked_at is null and version = ?",
                Timestamp.from(at), actor, reason, t, id, v) == 1;
    }

    @Override
    public List<Tag> forPatient(String t, String patientId, Instant afterIssuedAt, String afterId, int limit) {
        if (afterIssuedAt == null) {
            return jdbc.query("select " + COLS + " from patient_access.health_id_tag where tenant_id = ? and patient_id = ? order by issued_at desc, id desc limit ?",
                    JdbcHealthIdTagRepository::map, t, patientId, limit);
        }
        return jdbc.query("select " + COLS + " from patient_access.health_id_tag where tenant_id = ? and patient_id = ? and (issued_at, id) < (?, ?) order by issued_at desc, id desc limit ?",
                JdbcHealthIdTagRepository::map, t, patientId, Timestamp.from(afterIssuedAt), afterId, limit);
    }
}
