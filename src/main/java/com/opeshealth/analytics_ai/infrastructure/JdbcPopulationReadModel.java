package com.opeshealth.analytics_ai.infrastructure;

import com.opeshealth.analytics_ai.application.PopulationReadModel;
import com.opeshealth.analytics_ai.domain.Population.RawCell;
import com.opeshealth.analytics_ai.domain.Population.RawCluster;
import com.opeshealth.analytics_ai.domain.Population.ReportingConfig;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** Aggregates over patient_access.patient (archived patients excluded). Only counts leave: no id, name or exact age. RLS comes from the surrounding tenant transaction; the tenant is in the predicate too. */
public class JdbcPopulationReadModel implements PopulationReadModel {
    private final JdbcTemplate jdbc;

    public JdbcPopulationReadModel(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public List<RawCell> registrationCounts(String t, Set<String> facilities, Instant from, Instant to, int band) {
        StringBuilder sql = new StringBuilder("select coalesce(facility_id, '') as fid, gender, (age_years / ?) * ? as band_start, count(*) as n from patient_access.patient where tenant_id = ? and archived_at is null");
        List<Object> args = new ArrayList<>(List.of(band, band, t));
        if (from != null) { sql.append(" and registered_at >= ?"); args.add(Timestamp.from(from)); }
        if (to != null) { sql.append(" and registered_at < ?"); args.add(Timestamp.from(to)); }
        scope(sql, args, facilities);
        sql.append(" group by fid, gender, band_start order by fid, gender, band_start limit 5000");
        return jdbc.query(sql.toString(), (rs, n) -> new RawCell(rs.getString("fid"), rs.getString("gender"), rs.getInt("band_start"), rs.getLong("n")), args.toArray());
    }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> facilities) {
        if (!facilities.contains(TenantContext.ALL_FACILITIES)) {
            if (facilities.isEmpty()) sql.append(" and false");
            else { sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(facilities.size(), "?"))).append(")"); args.addAll(facilities); }
        }
    }

    @Override
    public List<RawCluster> coverageCounts(String t, Set<String> facilities, Instant from, Instant to) {
        StringBuilder sql = new StringBuilder("select coalesce(region, '') as r, coalesce(health_district, '') as d, village as v, count(*) as n from patient_access.patient where tenant_id = ? and archived_at is null");
        List<Object> args = new ArrayList<>(List.of(t));
        if (from != null) { sql.append(" and registered_at >= ?"); args.add(Timestamp.from(from)); }
        if (to != null) { sql.append(" and registered_at < ?"); args.add(Timestamp.from(to)); }
        scope(sql, args, facilities);
        sql.append(" group by r, d, v order by r, d, v limit 5000");
        return jdbc.query(sql.toString(), (rs, n) -> new RawCluster(rs.getString("r"), rs.getString("d"), rs.getString("v"), rs.getLong("n")), args.toArray());
    }

    @Override
    public ReportingConfig config(String t) {
        return jdbc.query("select min_cell_size, version from analytics_ai.reporting_config where tenant_id = ?",
                rs -> rs.next() ? new ReportingConfig(rs.getInt(1), rs.getLong(2)) : new ReportingConfig(null, 0), t);
    }

    @Override
    public boolean saveConfig(String t, int minCellSize, long expected, String actor) {
        if (expected == 0) {
            return jdbc.update("insert into analytics_ai.reporting_config (tenant_id, min_cell_size, version, updated_by) values (?, ?, 1, ?) on conflict (tenant_id) do nothing",
                    t, minCellSize, actor) == 1;
        }
        return jdbc.update("update analytics_ai.reporting_config set min_cell_size = ?, version = version + 1, updated_by = ?, updated_at = now() where tenant_id = ? and version = ?",
                minCellSize, actor, t, expected) == 1;
    }
}
