package com.opeshealth.specialties.infrastructure.oncology;

import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.application.oncology.RegimenRepository;
import com.opeshealth.specialties.domain.oncology.Regimens.Regimen;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcRegimenRepository implements RegimenRepository {
    private static final String COLS = "id, name, description, active, created_by_actor, created_at, updated_by_actor, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcRegimenRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Regimen row(ResultSet rs, int n) throws SQLException {
        return new Regimen(rs.getString("id"), rs.getString("name"), rs.getString("description"), rs.getBoolean("active"), rs.getString("created_by_actor"),
                rs.getTimestamp("created_at").toInstant(), rs.getString("updated_by_actor"), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public void insert(String t, Regimen r) {
        jdbc.update("insert into specialties.oncology_regimen (tenant_id, " + COLS + ") values (?,?,?,?,?,?,?,?,?,?)", t, r.id(), r.name(), r.description(), r.active(),
                r.createdByActor(), Timestamp.from(r.createdAt()), r.updatedByActor(), Timestamp.from(r.updatedAt()), r.version());
    }

    @Override
    public boolean update(String t, Regimen r, long expectedVersion) {
        return jdbc.update("update specialties.oncology_regimen set name = ?, description = ?, active = ?, updated_by_actor = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                r.name(), r.description(), r.active(), r.updatedByActor(), Timestamp.from(r.updatedAt()), r.version(), t, r.id(), expectedVersion) == 1;
    }

    @Override
    public Optional<Regimen> find(String t, String id) {
        return jdbc.query("select " + COLS + " from specialties.oncology_regimen where tenant_id = ? and id = ?", JdbcRegimenRepository::row, t, id).stream().findFirst();
    }

    @Override
    public Page<Regimen> list(String t, Boolean active, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from specialties.oncology_regimen where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (active != null) { sql.append(" and active = ?"); args.add(active); }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (created_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Regimen> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcRegimenRepository::row, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Regimen last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        return new Page<>(rows, next);
    }

    @Override
    public boolean activeExists(String t, String regimenId) {
        Integer n = jdbc.queryForObject("select count(*) from specialties.oncology_regimen where tenant_id = ? and id = ? and active", Integer.class, t, regimenId);
        return n != null && n > 0;
    }
}
