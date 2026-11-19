package com.opeshealth.patient_access.infrastructure.mobile;

import com.opeshealth.patient_access.application.mobile.WristbandRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcWristbandRepository implements WristbandRepository {
    private final JdbcTemplate jdbc;

    public JdbcWristbandRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Wristband map(ResultSet rs, int n) throws SQLException {
        Timestamp r = rs.getTimestamp("revoked_at"), x = rs.getTimestamp("expires_at");
        return new Wristband(rs.getString("code"), rs.getString("patient_id"), rs.getString("facility_id"), rs.getString("issued_by"), rs.getTimestamp("issued_at").toInstant(),
                r == null ? null : r.toInstant(), rs.getString("revoked_by"), x == null ? null : x.toInstant());
    }

    @Override
    public Optional<Wristband> find(String t, String code) {
        return jdbc.query("select code, patient_id, facility_id, issued_by, issued_at, revoked_at, revoked_by, expires_at from patient_access.patient_wristband where tenant_id = ? and code = ?",
                JdbcWristbandRepository::map, t, code).stream().findFirst();
    }

    @Override
    public int revokeActive(String t, String patientId, String actor, Instant at) {
        return jdbc.update("update patient_access.patient_wristband set revoked_at = ?, revoked_by = ? where tenant_id = ? and patient_id = ? and revoked_at is null",
                Timestamp.from(at), actor, t, patientId);
    }

    @Override
    public void insert(String t, Wristband w) {
        jdbc.update("insert into patient_access.patient_wristband (tenant_id, code, patient_id, facility_id, issued_by, issued_at, expires_at) values (?,?,?,?,?,?,?)",
                t, w.code(), w.patientId(), w.facilityId(), w.issuedBy(), Timestamp.from(w.issuedAt()), w.expiresAt() == null ? null : Timestamp.from(w.expiresAt()));
    }

    @Override
    public int revokeActiveIssuedBefore(String t, String patientId, Instant issuedBefore, String actor, Instant at) {
        return jdbc.update("update patient_access.patient_wristband set revoked_at = ?, revoked_by = ? where tenant_id = ? and patient_id = ? and revoked_at is null and issued_at <= ?",
                Timestamp.from(at), actor, t, patientId, Timestamp.from(issuedBefore));
    }
}
