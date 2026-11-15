package com.opeshealth.specialties.infrastructure.clinicforms;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.application.clinicforms.ClinicFormRepository;
import com.opeshealth.specialties.domain.clinicforms.ClinicForm;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** JdbcTemplate adapter for the Pass 11a clinic-forms tables (D536). Table names come only from the fixed module specs, never from input. */
public class JdbcClinicFormRepository implements ClinicFormRepository {
    private static final java.util.regex.Pattern TABLE = java.util.regex.Pattern.compile("specialties\\.[a-z_]+");
    private static final String COLS = "id, facility_id, patient_id, form_type, notes, answers::text as answers, created_by_actor, created_at, updated_by_actor, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcClinicFormRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static String t(String table) {
        if (!TABLE.matcher(table).matches()) throw new IllegalStateException("bad table");
        return table;
    }

    private static ClinicForm row(ResultSet rs, int n) throws SQLException {
        return new ClinicForm(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("form_type"), rs.getString("notes"), rs.getString("answers"),
                rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant(), rs.getString("updated_by_actor"), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    @Override
    public void insert(String table, String tenantId, ClinicForm f) {
        jdbc.update("insert into " + t(table) + " (tenant_id, id, facility_id, patient_id, form_type, notes, answers, created_by_actor, created_at, updated_by_actor, updated_at, version) values (?,?,?,?,?,?,?::jsonb,?,?,?,?,?)",
                tenantId, f.id(), f.facilityId(), f.patientId(), f.formType(), f.notes(), f.answersJson(), f.createdByActor(), Timestamp.from(f.createdAt()), f.updatedByActor(), Timestamp.from(f.updatedAt()), f.version());
    }

    @Override
    public boolean update(String table, String tenantId, ClinicForm f, long expectedVersion) {
        return jdbc.update("update " + t(table) + " set notes = ?, answers = ?::jsonb, updated_by_actor = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                f.notes(), f.answersJson(), f.updatedByActor(), Timestamp.from(f.updatedAt()), f.version(), tenantId, f.id(), expectedVersion) == 1;
    }

    @Override
    public Optional<ClinicForm> find(String table, String tenantId, String id) {
        return jdbc.query("select " + COLS + " from " + t(table) + " where tenant_id = ? and id = ?", JdbcClinicFormRepository::row, tenantId, id).stream().findFirst();
    }

    @Override
    public Page<ClinicForm> list(String table, String tenantId, String patientId, String formType, Set<String> hiddenTypes, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from " + t(table) + " where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(tenantId));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (formType != null) { sql.append(" and form_type = ?"); args.add(formType); }
        if (!hiddenTypes.isEmpty()) {
            sql.append(" and form_type not in (").append(String.join(",", Collections.nCopies(hiddenTypes.size(), "?"))).append(")");
            args.addAll(hiddenTypes);
        }
        scope(sql, args, facilityScope);
        if (cursor != null && !cursor.isBlank()) {
            String[] c;
            Instant at;
            try {
                c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                at = Instant.parse(c[0]);
                if (c.length != 2) throw new IllegalArgumentException("cursor");
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("invalid cursor");
            }
            sql.append(" and (created_at, id) < (?, ?)");
            args.add(Timestamp.from(at));
            args.add(c[1]);
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<ClinicForm> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcClinicFormRepository::row, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            ClinicForm last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        return new Page<>(rows, next);
    }

    @Override
    public Map<String, Long> countByType(String table, String tenantId, Set<String> facilityScope, Instant from, Instant to) {
        StringBuilder sql = new StringBuilder("select form_type, count(*) as n from " + t(table) + " where tenant_id = ? and created_at >= ? and created_at < ?");
        List<Object> args = new ArrayList<>(List.of(tenantId, Timestamp.from(from), Timestamp.from(to)));
        scope(sql, args, facilityScope);
        sql.append(" group by form_type order by form_type");
        Map<String, Long> out = new LinkedHashMap<>();
        jdbc.query(sql.toString(), rs -> { out.put(rs.getString("form_type"), rs.getLong("n")); }, args.toArray());
        return out;
    }
}
