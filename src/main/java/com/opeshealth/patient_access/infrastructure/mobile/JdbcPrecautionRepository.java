package com.opeshealth.patient_access.infrastructure.mobile;

import com.opeshealth.patient_access.application.mobile.PrecautionRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcPrecautionRepository implements PrecautionRepository {
    private static final String COLS = "id, patient_id, facility_id, precaution, note, started_at, started_by, ended_at, ended_by, version";
    private final JdbcTemplate jdbc;

    public JdbcPrecautionRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Precaution map(ResultSet rs, int n) throws SQLException {
        Timestamp e = rs.getTimestamp("ended_at");
        return new Precaution(rs.getString("id"), rs.getString("patient_id"), rs.getString("facility_id"), rs.getString("precaution"), rs.getString("note"),
                rs.getTimestamp("started_at").toInstant(), rs.getString("started_by"), e == null ? null : e.toInstant(), rs.getString("ended_by"), rs.getLong("version"));
    }

    @Override
    public Optional<Precaution> find(String t, String id) {
        return jdbc.query("select " + COLS + " from patient_access.patient_precaution where tenant_id = ? and id = ?", JdbcPrecautionRepository::map, t, id).stream().findFirst();
    }

    @Override
    public boolean activeExists(String t, String patientId, String type) {
        Long n = jdbc.queryForObject("select count(*) from patient_access.patient_precaution where tenant_id = ? and patient_id = ? and precaution = ? and ended_at is null", Long.class, t, patientId, type);
        return n != null && n > 0;
    }

    @Override
    public void insert(String t, Precaution p) {
        jdbc.update("insert into patient_access.patient_precaution (tenant_id, id, patient_id, facility_id, precaution, note, started_at, started_by, version) values (?,?,?,?,?,?,?,?,?)",
                t, p.id(), p.patientId(), p.facilityId(), p.type(), p.note(), Timestamp.from(p.startedAt()), p.startedBy(), p.version());
    }

    @Override
    public boolean end(String t, String id, String actor, Instant at, long expected) {
        return jdbc.update("update patient_access.patient_precaution set ended_at = ?, ended_by = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and ended_at is null",
                Timestamp.from(at), actor, t, id, expected) == 1;
    }

    @Override
    public List<Precaution> forPatient(String t, String patientId, boolean activeOnly) {
        return jdbc.query("select " + COLS + " from patient_access.patient_precaution where tenant_id = ? and patient_id = ?" + (activeOnly ? " and ended_at is null" : "")
                + " order by started_at desc, id desc limit 100", JdbcPrecautionRepository::map, t, patientId);
    }
}
