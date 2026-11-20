package com.opeshealth.workforce.infrastructure;

import com.opeshealth.workforce.application.StaffProfileRepository;
import com.opeshealth.workforce.domain.StaffProfile.Education;
import com.opeshealth.workforce.domain.StaffProfile.Profile;
import com.opeshealth.workforce.domain.StaffProfile.Work;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Tenant id in every predicate and forced RLS underneath. */
public class JdbcStaffProfileRepository implements StaffProfileRepository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate jdbc;

    public JdbcStaffProfileRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static final String P = "id, facility_id, staff_id, staff_role_code, full_name, role, department, status, onmc_license_number, license_expiry_date, version";

    private static Person person(ResultSet rs, int n) throws SQLException {
        java.sql.Date d = rs.getDate("license_expiry_date");
        return new Person(rs.getString("id"), rs.getString("facility_id"), rs.getString("staff_id"), rs.getString("staff_role_code"), rs.getString("full_name"), rs.getString("role"), rs.getString("department"),
                rs.getString("status"), rs.getString("onmc_license_number"), d == null ? null : d.toLocalDate(), rs.getLong("version"));
    }

    @Override
    public Optional<Person> person(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + P + " from workforce.staff_employee where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcStaffProfileRepository::person, t, id).stream().findFirst();
    }

    @Override
    public Optional<String> employeeIdOfSubject(String t, String subject) {
        return jdbc.queryForList("select employee_id from workforce.employee_login_link where tenant_id = ? and subject_id = ?", String.class, t, subject).stream().findFirst();
    }

    @Override
    public Optional<Profile> profile(String t, String id, boolean forUpdate) {
        return jdbc.query("select employee_id, date_of_birth, about, specialty, license_issuing_body, years_of_experience, languages::text, education::text, work_history::text, has_photo, version, updated_at "
                + "from workforce.staff_profile where tenant_id = ? and employee_id = ?" + (forUpdate ? " for update" : ""), (rs, n) -> {
                    java.sql.Date d = rs.getDate(2);
                    int y = rs.getInt(6);
                    Integer years = rs.wasNull() ? null : y;
                    return new Profile(rs.getString(1), d == null ? null : d.toLocalDate(), rs.getString(3), rs.getString(4), rs.getString(5), years,
                            JSON.readValue(rs.getString(7), new TypeReference<List<String>>() {}), JSON.readValue(rs.getString(8), new TypeReference<List<Education>>() {}),
                            JSON.readValue(rs.getString(9), new TypeReference<List<Work>>() {}), rs.getBoolean(10), rs.getLong(11), rs.getTimestamp(12).toInstant());
                }, t, id).stream().findFirst();
    }

    @Override
    public boolean saveProfile(String t, Profile p, long expectedVersion, String actor, Instant at) {
        Object[] cols = {p.dateOfBirth() == null ? null : java.sql.Date.valueOf(p.dateOfBirth()), p.about(), p.specialty(), p.licenseIssuingBody(), p.yearsOfExperience(),
                JSON.writeValueAsString(p.languages()), JSON.writeValueAsString(p.education()), JSON.writeValueAsString(p.workHistory()), p.hasPhoto(), Timestamp.from(at), actor};
        if (expectedVersion == 0) {
            List<Object> a = new ArrayList<>(List.of(t, p.employeeId()));
            Collections.addAll(a, cols);
            return jdbc.update("insert into workforce.staff_profile (tenant_id, employee_id, date_of_birth, about, specialty, license_issuing_body, years_of_experience, languages, education, work_history, has_photo, updated_at, updated_by, version) "
                    + "values (?,?,?,?,?,?,?,?::jsonb,?::jsonb,?::jsonb,?,?,?,1) on conflict (tenant_id, employee_id) do nothing", a.toArray()) > 0;
        }
        List<Object> a = new ArrayList<>();
        Collections.addAll(a, cols);
        a.addAll(List.of(t, p.employeeId(), expectedVersion));
        return jdbc.update("update workforce.staff_profile set date_of_birth = ?, about = ?, specialty = ?, license_issuing_body = ?, years_of_experience = ?, languages = ?::jsonb, education = ?::jsonb, work_history = ?::jsonb, "
                + "has_photo = ?, updated_at = ?, updated_by = ?, version = version + 1 where tenant_id = ? and employee_id = ? and version = ?", a.toArray()) > 0;
    }

    @Override
    public boolean saveHrFields(String t, String id, long expectedVersion, String department, String licenseNumber, LocalDate exp, String roleCode) {
        return jdbc.update("update workforce.staff_employee set department = coalesce(?, department), onmc_license_number = coalesce(?, onmc_license_number), license_expiry_date = ?, "
                + "staff_role_code = coalesce(?, staff_role_code), version = version + 1 where tenant_id = ? and id = ? and version = ? and status <> 'offboarded'",
                department, licenseNumber, exp == null ? null : java.sql.Date.valueOf(exp), roleCode, t, id, expectedVersion) > 0;
    }

    @Override
    public void savePhoto(String t, String id, Photo p, String actor) {
        jdbc.update("insert into workforce.staff_photo (tenant_id, employee_id, content_type, bytes, sha256, uploaded_at, uploaded_by) values (?,?,?,?,?,?,?) on conflict (tenant_id, employee_id) do update set "
                + "content_type = excluded.content_type, bytes = excluded.bytes, sha256 = excluded.sha256, uploaded_at = excluded.uploaded_at, uploaded_by = excluded.uploaded_by",
                t, id, p.contentType(), p.bytes(), p.sha256(), Timestamp.from(p.uploadedAt()), actor);
    }

    @Override
    public Optional<Photo> photo(String t, String id) {
        return jdbc.query("select content_type, bytes, sha256, uploaded_at from workforce.staff_photo where tenant_id = ? and employee_id = ?",
                (rs, n) -> new Photo(rs.getString(1), rs.getBytes(2), rs.getString(3), rs.getTimestamp(4).toInstant()), t, id).stream().findFirst();
    }

    @Override
    public List<Person> people(String t, String q, Set<String> scope, int limit) {
        StringBuilder sql = new StringBuilder("select " + P + " from workforce.staff_employee where tenant_id = ? and status <> 'offboarded'");
        List<Object> args = new ArrayList<>(List.of(t));
        if (q != null) {
            String like = "%" + q.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            sql.append(" and (lower(full_name) like ? or lower(staff_id) like ?)");
            args.add(like); args.add(like);
        }
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and facility_id is null");
            else { sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
        }
        sql.append(" order by full_name, id limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), JdbcStaffProfileRepository::person, args.toArray());
    }

    @Override
    public List<Assignment> history(String t, String id) {
        return jdbc.query("select staff_id, from_department, to_department, from_role_code, to_role_code, changed_at, changed_by from workforce.staff_assignment_history where tenant_id = ? and employee_id = ? order by changed_at desc, id limit 200",
                (rs, n) -> new Assignment(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getString(7)), t, id);
    }

    @Override
    public List<Prefix> customPrefixes(String t) {
        return jdbc.query("select role_code, prefix, version from workforce.staff_id_prefix where tenant_id = ? order by role_code",
                (rs, n) -> new Prefix(rs.getString(1), rs.getString(2), true, rs.getLong(3)), t);
    }

    @Override
    public boolean savePrefix(String t, String roleCode, String prefix, long expectedVersion, String actor, Instant at) {
        if (expectedVersion == 0)
            return jdbc.update("insert into workforce.staff_id_prefix (tenant_id, role_code, prefix, updated_at, updated_by, version) values (?,?,?,?,?,1) on conflict (tenant_id, role_code) do nothing",
                    t, roleCode, prefix, Timestamp.from(at), actor) == 1;
        return jdbc.update("update workforce.staff_id_prefix set prefix = ?, updated_at = ?, updated_by = ?, version = version + 1 where tenant_id = ? and role_code = ? and version = ?",
                prefix, Timestamp.from(at), actor, t, roleCode, expectedVersion) == 1;
    }

    @Override
    public ReminderSettings reminderSettings(String t) {
        return jdbc.query("select license_reminder_days, version from workforce.staff_profile_settings where tenant_id = ?", (rs, n) -> new ReminderSettings(rs.getInt(1), rs.getLong(2)), t)
                .stream().findFirst().orElse(new ReminderSettings(null, 0));
    }

    @Override
    public boolean saveReminderDays(String t, int days, long expectedVersion, String actor, Instant at) {
        if (expectedVersion == 0)
            return jdbc.update("insert into workforce.staff_profile_settings (tenant_id, license_reminder_days, updated_at, updated_by, version) values (?,?,?,?,1) on conflict (tenant_id) do nothing",
                    t, days, Timestamp.from(at), actor) == 1;
        return jdbc.update("update workforce.staff_profile_settings set license_reminder_days = ?, updated_at = ?, updated_by = ?, version = version + 1 where tenant_id = ? and version = ?",
                days, Timestamp.from(at), actor, t, expectedVersion) == 1;
    }

    @Override
    public Optional<String> specialtyOf(String t, String id) {
        return jdbc.queryForList("select specialty from workforce.staff_profile where tenant_id = ? and employee_id = ?", String.class, t, id).stream().filter(java.util.Objects::nonNull).findFirst();
    }
}
