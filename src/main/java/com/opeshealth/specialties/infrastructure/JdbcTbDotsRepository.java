package com.opeshealth.specialties.infrastructure;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.application.TbDotsRepository;
import com.opeshealth.specialties.domain.TbDots;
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

public class JdbcTbDotsRepository implements TbDotsRepository {
    private static final String COLS = "id, facility_id, patient_id, enrollment_date, phase, genexpert_status, adherence_pct, status, enrolled_by_actor, enrolled_at, version";
    private final JdbcTemplate jdbc;

    public JdbcTbDotsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static TbDots.Record map(ResultSet rs, int n) throws SQLException {
        return new TbDots.Record(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getDate("enrollment_date").toLocalDate(), TbDots.Phase.fromWire(rs.getString("phase")),
                TbDots.GeneXpert.fromWire(rs.getString("genexpert_status")), rs.getInt("adherence_pct"), TbDots.Status.fromDb(rs.getString("status")), rs.getString("enrolled_by_actor"),
                rs.getTimestamp("enrolled_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public void insert(String t, TbDots.Record r) {
        jdbc.update("insert into specialties.tb_dots_record (tenant_id, id, facility_id, patient_id, enrollment_date, phase, genexpert_status, adherence_pct, status, enrolled_by_actor, enrolled_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                t, r.id(), r.facilityId(), r.patientId(), java.sql.Date.valueOf(r.enrollmentDate()), r.phase().wire(), r.geneXpert().wire(), r.adherencePct(), r.status().db(), r.enrolledByActor(), Timestamp.from(r.enrolledAt()), r.version());
    }

    @Override
    public Optional<TbDots.Record> find(String t, String id) {
        return jdbc.query("select " + COLS + " from specialties.tb_dots_record where tenant_id = ? and id = ?", JdbcTbDotsRepository::map, t, id).stream().findFirst();
    }

    @Override
    public Page<TbDots.Record> list(String t, String patientId, TbDots.Status status, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from specialties.tb_dots_record where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and facility_id is null");
            else { sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
        }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (enrolled_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by enrolled_at desc, id desc limit ?");
        args.add(limit + 1);
        List<TbDots.Record> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcTbDotsRepository::map, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            TbDots.Record last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.enrolledAt() + "|" + last.id()).getBytes());
        }
        return new Page<>(rows, next);
    }
}
