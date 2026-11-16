package com.opeshealth.patient_access.infrastructure;

import com.opeshealth.patient_access.application.PatientRepository;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.domain.Patient.Coordinates;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** PostgreSQL adapter. RLS (tenant) is active because callers run inside TenantScopedTransactions; tenant_id is also bound explicitly. */
public class JdbcPatientRepository implements PatientRepository {

    private static final String COLS = "id, facility_id, clinic_number, national_health_id, full_name, age_years, gender, phone, village, "
            + "region, health_district, latitude, longitude, emergency_contact, preferred_language, registered_at, version";

    private final JdbcTemplate jdbc;

    public JdbcPatientRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public long nextCounter(String tenantId, String facilityId, String counterName, long start) {
        String f = facilityId == null ? "" : facilityId;
        // Single statement = atomic under concurrency (row lock on the counter row).
        Long used = jdbc.queryForObject(
                "insert into patient_access.facility_counter (tenant_id, facility_id, counter_name, next_value) values (?, ?, ?, ?) "
                        + "on conflict (tenant_id, facility_id, counter_name) do update set next_value = patient_access.facility_counter.next_value + 1 "
                        + "returning next_value - 1",
                Long.class, tenantId, f, counterName, start + 1);
        return used;
    }

    @Override
    public void insert(String tenantId, Patient p, String createdBy) {
        Coordinates c = p.coordinates();
        jdbc.update("insert into patient_access.patient (tenant_id, id, facility_id, clinic_number, national_health_id, full_name, age_years, gender, "
                        + "phone, village, region, health_district, latitude, longitude, emergency_contact, preferred_language, registered_at, version) "
                        + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                tenantId, p.id(), p.facilityId(), p.clinicNumber(), p.nationalHealthId(), p.fullName(), p.ageYears(), p.gender().db(), p.phone(),
                p.village(), p.region(), p.healthDistrict(), c == null ? null : c.lat(), c == null ? null : c.lng(), p.emergencyContact(),
                p.preferredLanguage() == null ? null : p.preferredLanguage().db(), Timestamp.from(p.registeredAt()), p.version());
        writeLists(tenantId, p);
    }

    @Override
    public Optional<Numbering> findNumbering(String tenantId, String facilityId) {
        List<Numbering> r = jdbc.query("select prefix, start_value from patient_access.numbering_config where tenant_id = ? and facility_id in (?, '') "
                + "order by (facility_id = '') asc limit 1", (rs, i) -> new Numbering(rs.getString(1), rs.getLong(2)), tenantId, facilityId == null ? "" : facilityId);
        return r.stream().findFirst();
    }

    @Override
    public void upsertNumbering(String tenantId, String facilityId, String prefix, long start, String actor) {
        jdbc.update("insert into patient_access.numbering_config (tenant_id, facility_id, prefix, start_value, updated_by) values (?,?,?,?,?) "
                + "on conflict (tenant_id, facility_id) do update set prefix = excluded.prefix, start_value = excluded.start_value, "
                + "updated_by = excluded.updated_by, updated_at = now()", tenantId, facilityId == null ? "" : facilityId, prefix, start, actor);
    }

    @Override
    public boolean counterExists(String tenantId, String facilityId, String counterName) {
        Integer n = jdbc.queryForObject("select count(*) from patient_access.facility_counter where tenant_id=? and facility_id=? and counter_name=?",
                Integer.class, tenantId, facilityId == null ? "" : facilityId, counterName);
        return n != null && n > 0;
    }

    @Override
    public boolean updateClinicNumber(String tenantId, String id, String newNumber, long expectedVersion) {
        return jdbc.update("update patient_access.patient set clinic_number=?, version=version+1, updated_at=now() "
                + "where tenant_id=? and id=? and version=? and archived_at is null", newNumber, tenantId, id, expectedVersion) > 0;
    }

    @Override
    public void addNumberHistory(String tenantId, Patient before, String newNumber, String reason, String actor) {
        jdbc.update("insert into patient_access.clinic_number_history (tenant_id, patient_id, facility_id, old_number, new_number, reason, changed_by) "
                + "values (?,?,?,?,?,?,?)", tenantId, before.id(), before.facilityId(), before.clinicNumber(), newNumber, reason, actor);
    }

    @Override
    public Optional<Patient> find(String tenantId, String id, boolean includeArchived) {
        List<Patient> r = jdbc.query("select " + COLS + " from patient_access.patient where tenant_id = ? and id = ?"
                + (includeArchived ? "" : " and archived_at is null"), (rs, i) -> map(rs, tenantId), tenantId, id);
        return r.stream().findFirst();
    }

    @Override
    public void ensureCounterAtLeast(String tenantId, String facilityId, String counterName, long minNext) {
        jdbc.update("insert into patient_access.facility_counter (tenant_id, facility_id, counter_name, next_value) values (?, ?, ?, ?) "
                + "on conflict (tenant_id, facility_id, counter_name) do update set next_value = greatest(patient_access.facility_counter.next_value, excluded.next_value)",
                tenantId, facilityId == null ? "" : facilityId, counterName, minNext);
    }

    @Override
    public boolean clinicNumberTaken(String tenantId, String facilityId, String clinicNumber) {
        Integer n = jdbc.queryForObject("select count(*) from patient_access.patient where tenant_id = ? and coalesce(facility_id,'') = ? and clinic_number = ?",
                Integer.class, tenantId, facilityId == null ? "" : facilityId, clinicNumber);
        return n != null && n > 0;
    }

    @Override
    public void saveMigrationRun(String tenantId, String runId, String facilityId, String actor, boolean dryRun, String reportJson) {
        jdbc.update("insert into patient_access.migration_run (tenant_id, id, facility_id, actor, dry_run, report) values (?,?,?,?,?,?::jsonb)",
                tenantId, runId, facilityId, actor, dryRun, reportJson);
    }

    @Override
    public boolean isArchived(String tenantId, String id) {
        Boolean b = jdbc.queryForObject("select coalesce(bool_or(archived_at is not null), false) from patient_access.patient where tenant_id = ? and id = ?", Boolean.class, tenantId, id);
        return Boolean.TRUE.equals(b);
    }

    @Override
    public boolean update(String tenantId, Patient p, long expectedVersion) {
        Coordinates c = p.coordinates();
        int n = jdbc.update("update patient_access.patient set national_health_id=?, full_name=?, age_years=?, gender=?, phone=?, village=?, region=?, "
                        + "health_district=?, latitude=?, longitude=?, emergency_contact=?, preferred_language=?, version=version+1, updated_at=now() "
                        + "where tenant_id=? and id=? and version=? and archived_at is null",
                p.nationalHealthId(), p.fullName(), p.ageYears(), p.gender().db(), p.phone(), p.village(), p.region(), p.healthDistrict(),
                c == null ? null : c.lat(), c == null ? null : c.lng(), p.emergencyContact(),
                p.preferredLanguage() == null ? null : p.preferredLanguage().db(), tenantId, p.id(), expectedVersion);
        if (n == 0) return false;
        jdbc.update("delete from patient_access.patient_allergy where tenant_id=? and patient_id=?", tenantId, p.id());
        jdbc.update("delete from patient_access.patient_chronic_condition where tenant_id=? and patient_id=?", tenantId, p.id());
        writeLists(tenantId, p);
        return true;
    }

    @Override
    public boolean archive(String tenantId, String id, String actor, String reason, Instant at) {
        return jdbc.update("update patient_access.patient set archived_at=?, archived_by=?, archive_reason=?, version=version+1, updated_at=now() "
                + "where tenant_id=? and id=? and archived_at is null", Timestamp.from(at), actor, reason, tenantId, id) > 0;
    }

    @Override
    public Page list(String tenantId, Query q, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from patient_access.patient where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(tenantId));
        if (!q.includeArchived()) sql.append(" and archived_at is null");
        Set<String> scope = q.facilityScope();
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) {
                sql.append(" and facility_id is null");
            } else {
                sql.append(" and (facility_id is null or facility_id in (")
                        .append(String.join(",", java.util.Collections.nCopies(scope.size(), "?"))).append("))");
                args.addAll(scope);
            }
        }
        switch (q.bracket()) {
            case PEDIATRIC -> sql.append(" and age_years < 15");
            case ADULT -> sql.append(" and age_years >= 15 and age_years < 65");
            case GERIATRIC -> sql.append(" and age_years >= 65");
            case ALL -> { }
        }
        if (!q.text().isBlank()) {
            // Same fields and case-insensitive substring semantics as searchPatients (E:1357).
            String like = "%" + q.text().toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            sql.append(" and (lower(full_name) like ? or lower(clinic_number) like ? or lower(coalesce(national_health_id,'')) like ? "
                    + "or lower(id) like ? or lower(village) like ? or lower(coalesce(health_district,'')) like ? or lower(phone) like ?)");
            for (int i = 0; i < 7; i++) args.add(like);
        }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (registered_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by registered_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Patient> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> map(rs, tenantId), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Patient last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.registeredAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }

    @Override
    public AgeBracketStats ageBracketStats(String tenantId, Set<String> scope, boolean includeArchived) {
        StringBuilder sql = new StringBuilder("select count(*) filter (where age_years < 15), count(*) filter (where age_years >= 15 and age_years < 65), "
                + "count(*) filter (where age_years >= 65) from patient_access.patient where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(tenantId));
        if (!includeArchived) sql.append(" and archived_at is null");
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) {
                sql.append(" and facility_id is null");
            } else {
                sql.append(" and (facility_id is null or facility_id in (")
                        .append(String.join(",", java.util.Collections.nCopies(scope.size(), "?"))).append("))");
                args.addAll(scope);
            }
        }
        return jdbc.queryForObject(sql.toString(), (rs, i) -> {
            long ped = rs.getLong(1), adu = rs.getLong(2), ger = rs.getLong(3);
            return new AgeBracketStats(ped + adu + ger, ped, adu, ger);
        }, args.toArray());
    }

    private void writeLists(String tenantId, Patient p) {
        for (int i = 0; i < p.knownAllergies().size(); i++) {
            jdbc.update("insert into patient_access.patient_allergy (tenant_id, patient_id, position, facility_id, allergy) values (?,?,?,?,?)",
                    tenantId, p.id(), i, p.facilityId(), p.knownAllergies().get(i));
        }
        for (int i = 0; i < p.chronicConditions().size(); i++) {
            jdbc.update("insert into patient_access.patient_chronic_condition (tenant_id, patient_id, position, facility_id, condition) values (?,?,?,?,?)",
                    tenantId, p.id(), i, p.facilityId(), p.chronicConditions().get(i));
        }
    }

    private Patient map(ResultSet rs, String tenantId) throws SQLException {
        String id = rs.getString("id");
        java.math.BigDecimal lat = rs.getBigDecimal("latitude");      // numeric(9,6) -> BigDecimal (never cast to Double)
        java.math.BigDecimal lng = rs.getBigDecimal("longitude");
        return new Patient(id, rs.getString("facility_id"), rs.getString("clinic_number"), rs.getString("national_health_id"),
                rs.getString("full_name"), rs.getInt("age_years"), Patient.Gender.fromDb(rs.getString("gender")), rs.getString("phone"),
                rs.getString("village"), rs.getString("region"), rs.getString("health_district"),
                lat == null || lng == null ? null : new Coordinates(lat.doubleValue(), lng.doubleValue()), rs.getString("emergency_contact"),
                jdbc.queryForList("select allergy from patient_access.patient_allergy where tenant_id=? and patient_id=? order by position", String.class, tenantId, id),
                jdbc.queryForList("select condition from patient_access.patient_chronic_condition where tenant_id=? and patient_id=? order by position", String.class, tenantId, id),
                Patient.Language.fromDb(rs.getString("preferred_language")), rs.getTimestamp("registered_at").toInstant(), rs.getLong("version"));
    }
}
