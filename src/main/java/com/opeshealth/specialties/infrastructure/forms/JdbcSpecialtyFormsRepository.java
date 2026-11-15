package com.opeshealth.specialties.infrastructure.forms;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.application.forms.SpecialtyFormsRepository;
import com.opeshealth.specialties.application.forms.SpecialtyModule;
import com.opeshealth.specialties.domain.forms.SpecialtyForms.FormRecord;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter for every specialty form table (identical columns; the table name comes from the module's code constant, never from input). */
public class JdbcSpecialtyFormsRepository implements SpecialtyFormsRepository {
    private static final String COLS = "id, facility_id, patient_id, form_type, notes, answers::text as answers, regimen_id, recorded_by_actor, recorded_at, updated_by_actor, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcSpecialtyFormsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static String table(SpecialtyModule m) {
        if (!m.table().matches("specialties\\.[a-z_]+")) throw new IllegalStateException("bad table constant");
        return m.table();
    }

    private static FormRecord row(ResultSet rs, int n) throws SQLException {
        return new FormRecord(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("form_type"), rs.getString("notes"), rs.getString("answers"),
                rs.getString("regimen_id"), rs.getString("recorded_by_actor"), rs.getTimestamp("recorded_at").toInstant(), rs.getString("updated_by_actor"),
                rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    @Override
    public void insert(SpecialtyModule m, String t, FormRecord r) {
        jdbc.update("insert into " + table(m) + " (tenant_id, id, facility_id, patient_id, form_type, notes, answers, regimen_id, recorded_by_actor, recorded_at, updated_by_actor, updated_at, version) values (?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?)",
                t, r.id(), r.facilityId(), r.patientId(), r.formType(), r.notes(), r.answersJson(), r.regimenId(), r.recordedByActor(), Timestamp.from(r.recordedAt()), r.updatedByActor(),
                Timestamp.from(r.updatedAt()), r.version());
    }

    @Override
    public boolean update(SpecialtyModule m, String t, FormRecord r, long expectedVersion) {
        return jdbc.update("update " + table(m) + " set notes = ?, answers = ?::jsonb, regimen_id = ?, updated_by_actor = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                r.notes(), r.answersJson(), r.regimenId(), r.updatedByActor(), Timestamp.from(r.updatedAt()), r.version(), t, r.id(), expectedVersion) == 1;
    }

    @Override
    public Optional<FormRecord> find(SpecialtyModule m, String t, String id) {
        return jdbc.query("select " + COLS + " from " + table(m) + " where tenant_id = ? and id = ?", JdbcSpecialtyFormsRepository::row, t, id).stream().findFirst();
    }

    @Override
    public Page<FormRecord> list(SpecialtyModule m, String t, String patientId, String formType, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from " + table(m) + " where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (formType != null) { sql.append(" and form_type = ?"); args.add(formType); }
        scope(sql, args, facilityScope);
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (recorded_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by recorded_at desc, id desc limit ?");
        args.add(limit + 1);
        List<FormRecord> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcSpecialtyFormsRepository::row, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            FormRecord last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.recordedAt() + "|" + last.id()).getBytes());
        }
        return new Page<>(rows, next);
    }

    @Override
    public Activity activity(SpecialtyModule m, String t, Instant from, Instant to, Set<String> facilityScope) {
        StringBuilder where = new StringBuilder(" from " + table(m) + " where tenant_id = ? and recorded_at >= ? and recorded_at < ?");
        List<Object> args = new ArrayList<>(List.of(t, Timestamp.from(from), Timestamp.from(to)));
        scope(where, args, facilityScope);
        List<TypeCount> counts = jdbc.query("select form_type, count(*) as n" + where + " group by form_type order by form_type", (rs, n) -> new TypeCount(rs.getString("form_type"), rs.getLong("n")), args.toArray());
        Long patients = jdbc.queryForObject("select count(distinct patient_id)" + where, Long.class, args.toArray());
        return new Activity(counts, patients == null ? 0 : patients);
    }
}
