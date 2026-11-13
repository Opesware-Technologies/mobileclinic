package com.opeshealth.specialties.infrastructure;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.SpecialtiesRepository;
import com.opeshealth.specialties.domain.Programs.*;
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
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.json.JsonMapper;

public class JdbcSpecialtiesRepository implements SpecialtiesRepository {
    private final JdbcTemplate jdbc;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public JdbcSpecialtiesRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    private <T> Page<T> page(StringBuilder sql, List<Object> args, String cursor, int limit, RowMapper<T> m, Function<T, String> id, Function<T, Instant> at) {
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (enrolled_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by enrolled_at desc, id desc limit ?");
        args.add(limit + 1);
        List<T> rows = new ArrayList<>(jdbc.query(sql.toString(), m, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            T last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((at.apply(last) + "|" + id.apply(last)).getBytes());
        }
        return new Page<>(rows, next);
    }

    private static final String PREG = "id, facility_id, patient_id, expected_delivery_date, gravidity, parity, status, risk_factors::text as risk_factors, enrolled_by_actor, enrolled_at, version";

    private Pregnancy preg(ResultSet rs, int n) throws SQLException {
        List<String> risks = mapper.readValue(rs.getString("risk_factors"), mapper.getTypeFactory().constructCollectionType(List.class, String.class));
        return new Pregnancy(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getDate("expected_delivery_date").toLocalDate(), rs.getInt("gravidity"), rs.getInt("parity"),
                PregnancyStatus.fromDb(rs.getString("status")), risks, rs.getString("enrolled_by_actor"), rs.getTimestamp("enrolled_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public void insertPregnancy(String t, Pregnancy p) {
        jdbc.update("insert into specialties.pregnancy_record (tenant_id, id, facility_id, patient_id, expected_delivery_date, gravidity, parity, status, risk_factors, enrolled_by_actor, enrolled_at, version) values (?,?,?,?,?,?,?,?,?::jsonb,?,?,?)",
                t, p.id(), p.facilityId(), p.patientId(), java.sql.Date.valueOf(p.expectedDeliveryDate()), p.gravidity(), p.parity(), p.status().db(), mapper.writeValueAsString(p.riskFactors()), p.enrolledByActor(),
                Timestamp.from(p.enrolledAt()), p.version());
    }

    @Override
    public Optional<Pregnancy> findPregnancy(String t, String id) {
        return jdbc.query("select " + PREG + " from specialties.pregnancy_record where tenant_id = ? and id = ?", this::preg, t, id).stream().findFirst();
    }

    @Override
    public Page<Pregnancy> pregnancies(String t, String patientId, PregnancyStatus status, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + PREG + " from specialties.pregnancy_record where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, facilityScope);
        return page(sql, args, cursor, limit, this::preg, Pregnancy::id, Pregnancy::enrolledAt);
    }

    private static final String HIV = "id, facility_id, patient_id, enrollment_date, art_start_date, regimen, latest_viral_load, latest_cd4, status, enrolled_by_actor, enrolled_at, version";

    private static Hiv hiv(ResultSet rs, int n) throws SQLException {
        java.sql.Date art = rs.getDate("art_start_date");
        long vl = rs.getLong("latest_viral_load");
        Long vlv = rs.wasNull() ? null : vl;
        long cd = rs.getLong("latest_cd4");
        Long cdv = rs.wasNull() ? null : cd;
        return new Hiv(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getDate("enrollment_date").toLocalDate(), art == null ? null : art.toLocalDate(), rs.getString("regimen"), vlv, cdv,
                HivStatus.fromDb(rs.getString("status")), rs.getString("enrolled_by_actor"), rs.getTimestamp("enrolled_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public void insertHiv(String t, Hiv h) {
        jdbc.update("insert into specialties.hiv_program_record (tenant_id, id, facility_id, patient_id, enrollment_date, art_start_date, regimen, latest_viral_load, latest_cd4, status, enrolled_by_actor, enrolled_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, h.id(), h.facilityId(), h.patientId(), java.sql.Date.valueOf(h.enrollmentDate()), h.artStartDate() == null ? null : java.sql.Date.valueOf(h.artStartDate()), h.regimen(), h.latestViralLoad(), h.latestCd4(),
                h.status().db(), h.enrolledByActor(), Timestamp.from(h.enrolledAt()), h.version());
    }

    @Override
    public Optional<Hiv> findHiv(String t, String id) {
        return jdbc.query("select " + HIV + " from specialties.hiv_program_record where tenant_id = ? and id = ?", JdbcSpecialtiesRepository::hiv, t, id).stream().findFirst();
    }

    @Override
    public Page<Hiv> hivRecords(String t, String patientId, HivStatus status, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + HIV + " from specialties.hiv_program_record where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, facilityScope);
        return page(sql, args, cursor, limit, JdbcSpecialtiesRepository::hiv, Hiv::id, Hiv::enrolledAt);
    }
}
