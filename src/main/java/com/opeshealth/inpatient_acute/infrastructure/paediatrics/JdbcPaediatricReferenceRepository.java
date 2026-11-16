package com.opeshealth.inpatient_acute.infrastructure.paediatrics;

import com.opeshealth.inpatient_acute.application.paediatrics.PaediatricReferenceRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcPaediatricReferenceRepository implements PaediatricReferenceRepository {
    private static final String META = "id, kind, indicator, sex, age_unit, tail_adjustment, source, version_label, row_count, active, imported_by, imported_at";
    private final JdbcTemplate jdbc;

    public JdbcPaediatricReferenceRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static RefSet row(ResultSet rs, boolean withPayload) throws SQLException {
        return new RefSet(rs.getString("id"), rs.getString("kind"), rs.getString("indicator"), rs.getString("sex"), rs.getString("age_unit"), rs.getBoolean("tail_adjustment"), rs.getString("source"),
                rs.getString("version_label"), rs.getInt("row_count"), rs.getBoolean("active"), rs.getString("imported_by"), rs.getTimestamp("imported_at").toInstant(), withPayload ? rs.getString("payload") : null);
    }

    @Override
    public void insert(String t, RefSet s) {
        jdbc.update("insert into inpatient_acute.paediatric_reference_set (tenant_id, " + META + ", payload) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb)", t, s.id(), s.kind(), s.indicator(), s.sex(), s.ageUnit(),
                s.tailAdjustment(), s.source(), s.versionLabel(), s.rowCount(), s.active(), s.importedBy(), Timestamp.from(s.importedAt()), s.payload());
    }

    @Override
    public void deactivateOthers(String t, String kind, String indicator, String sex) {
        jdbc.update("update inpatient_acute.paediatric_reference_set set active = false where tenant_id = ? and kind = ? and active and coalesce(indicator, '') = coalesce(?, '') and coalesce(sex, '') = coalesce(?, '')",
                t, kind, indicator, sex);
    }

    @Override
    public Optional<RefSet> findSet(String t, String id) {
        return jdbc.query("select " + META + ", payload::text as payload from inpatient_acute.paediatric_reference_set where tenant_id = ? and id = ?", (rs, n) -> row(rs, true), t, id).stream().findFirst();
    }

    @Override
    public Optional<RefSet> active(String t, String kind, String indicator, String sex) {
        return jdbc.query("select " + META + ", payload::text as payload from inpatient_acute.paediatric_reference_set where tenant_id = ? and kind = ? and active and coalesce(indicator, '') = coalesce(?, '') and coalesce(sex, '') = coalesce(?, '')",
                (rs, n) -> row(rs, true), t, kind, indicator, sex).stream().findFirst();
    }

    @Override
    public List<RefSet> list(String t, String kind, int limit) {
        StringBuilder sql = new StringBuilder("select " + META + " from inpatient_acute.paediatric_reference_set where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (kind != null) { sql.append(" and kind = ?"); args.add(kind); }
        sql.append(" order by imported_at desc, id desc limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), (rs, n) -> row(rs, false), args.toArray());
    }
}
