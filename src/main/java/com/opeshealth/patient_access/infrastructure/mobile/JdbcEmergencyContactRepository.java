package com.opeshealth.patient_access.infrastructure.mobile;

import com.opeshealth.patient_access.application.mobile.EmergencyContactRepository;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcEmergencyContactRepository implements EmergencyContactRepository {
    private static final String COLS = "id, patient_id, facility_id, full_name, phone, relationship, is_primary, created_at, created_by, version";
    private final JdbcTemplate jdbc;

    public JdbcEmergencyContactRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Contact map(ResultSet rs, int n) throws SQLException {
        return new Contact(rs.getString("id"), rs.getString("patient_id"), rs.getString("facility_id"), rs.getString("full_name"), rs.getString("phone"),
                rs.getString("relationship"), rs.getBoolean("is_primary"), rs.getTimestamp("created_at").toInstant(), rs.getString("created_by"), rs.getLong("version"));
    }

    @Override
    public List<Contact> active(String t, String patientId) {
        return jdbc.query("select " + COLS + " from patient_access.patient_emergency_contact where tenant_id = ? and patient_id = ? and removed_at is null"
                + " order by is_primary desc, created_at, id limit 20", JdbcEmergencyContactRepository::map, t, patientId);
    }

    @Override
    public Optional<Contact> find(String t, String patientId, String id) {
        return jdbc.query("select " + COLS + " from patient_access.patient_emergency_contact where tenant_id = ? and patient_id = ? and id = ? and removed_at is null",
                JdbcEmergencyContactRepository::map, t, patientId, id).stream().findFirst();
    }

    @Override
    public void insert(String t, Contact c) {
        jdbc.update("insert into patient_access.patient_emergency_contact (tenant_id, id, patient_id, facility_id, full_name, phone, relationship, is_primary, created_at, created_by, version)"
                + " values (?,?,?,?,?,?,?,?,?,?,?)", t, c.id(), c.patientId(), c.facilityId(), c.fullName(), c.phone(), c.relationship(), c.primary(), Timestamp.from(c.createdAt()),
                c.createdBy(), c.version());
    }

    @Override
    public boolean remove(String t, String id, String actor, Instant at, long expected) {
        return jdbc.update("update patient_access.patient_emergency_contact set removed_at = ?, removed_by = ?, is_primary = false, version = version + 1"
                + " where tenant_id = ? and id = ? and version = ? and removed_at is null", Timestamp.from(at), actor, t, id, expected) == 1;
    }

    @Override
    public void clearPrimary(String t, String patientId) {
        jdbc.update("update patient_access.patient_emergency_contact set is_primary = false, version = version + 1 where tenant_id = ? and patient_id = ? and is_primary and removed_at is null",
                t, patientId);
    }

    @Override
    public Optional<DateOfBirth> dateOfBirth(String t, String patientId) {
        return jdbc.query("select date_of_birth, date_of_birth_approximate from patient_access.patient where tenant_id = ? and id = ? and date_of_birth is not null",
                (rs, n) -> new DateOfBirth(rs.getDate("date_of_birth").toLocalDate(), rs.getBoolean("date_of_birth_approximate")), t, patientId).stream().findFirst();
    }

    @Override
    public boolean setDateOfBirth(String t, String patientId, DateOfBirth dob, int ageYears, long expected) {
        return jdbc.update("update patient_access.patient set date_of_birth = ?, date_of_birth_approximate = ?, age_years = ?, version = version + 1, updated_at = now()"
                + " where tenant_id = ? and id = ? and version = ?", Date.valueOf(dob.date()), dob.approximate(), ageYears, t, patientId, expected) == 1;
    }
}
