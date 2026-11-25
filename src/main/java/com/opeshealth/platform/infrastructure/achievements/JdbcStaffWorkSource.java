package com.opeshealth.platform.infrastructure.achievements;

import com.opeshealth.platform.application.achievements.StaffWorkSource;
import com.opeshealth.platform.application.achievements.StaffWorkSource.Kind;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Generic JDBC implementation of {@link StaffWorkSource} over a fixed list of {@link Spec}s that a module declares for ITS OWN tables (the module's
 * infrastructure builds the instance; this class never names a table itself). Every query filters tenant_id explicitly and runs under the caller's
 * forced-RLS transaction. Table/column names come from code constants only and are checked against a strict identifier pattern.
 */
public final class JdbcStaffWorkSource implements StaffWorkSource {
    /**
     * One metric over one table: rows whose {@code actorColumn} equals the caller and whose {@code timeColumn} is in the period, plus an optional fixed
     * {@code where} condition (SQL constant, no parameters). {@code patientColumn} (nullable) feeds the distinct-patients aggregate; with
     * {@code countDistinctPatients} the metric itself is the number of distinct patients rather than the number of rows.
     */
    public record Spec(Metric metric, String table, String actorColumn, String timeColumn, String where, String patientColumn, boolean countDistinctPatients) {
        private static final Pattern ID = Pattern.compile("[a-z_]+(\\.[a-z_]+)?");
        public Spec {
            if (!ID.matcher(table).matches() || !ID.matcher(actorColumn).matches() || !ID.matcher(timeColumn).matches()
                    || (patientColumn != null && !ID.matcher(patientColumn).matches())) throw new IllegalArgumentException("invalid identifier in " + metric.key());
            if (countDistinctPatients && patientColumn == null) throw new IllegalArgumentException("countDistinctPatients needs a patient column: " + metric.key());
        }
        public static Spec rows(String key, Set<String> roles, String table, String actor, String time, String where, String patient) {
            return new Spec(new Metric(key, roles, table + "." + actor, Kind.ACTION), table, actor, time, where, patient, false);
        }
        public static Spec detail(String key, Set<String> roles, String table, String actor, String time, String where, String patient) {
            return new Spec(new Metric(key, roles, table + "." + actor, Kind.DETAIL), table, actor, time, where, patient, false);
        }
        public static Spec distinctPatients(String key, Set<String> roles, String table, String actor, String time, String where, String patient) {
            return new Spec(new Metric(key, roles, table + "." + actor, Kind.PATIENTS), table, actor, time, where, patient, true);
        }
        String filter() { return " from " + table + " where tenant_id = ? and " + actorColumn + " = ? and " + timeColumn + " >= ? and " + timeColumn + " < ?" + (where == null ? "" : " and (" + where + ")"); }
    }

    private final JdbcTemplate jdbc;
    private final Map<String, Spec> specs = new HashMap<>();
    private final Set<Metric> metrics = new LinkedHashSet<>();

    public JdbcStaffWorkSource(JdbcTemplate jdbc, List<Spec> specs) {
        this.jdbc = jdbc;
        for (Spec s : specs) { if (this.specs.put(s.metric().key(), s) != null) throw new IllegalArgumentException("duplicate metric " + s.metric().key()); metrics.add(s.metric()); }
    }

    @Override public Set<Metric> metrics() { return Set.copyOf(metrics); }

    private Object[] args(String t, String actor, Instant from, Instant to) { return new Object[] {t, actor, Timestamp.from(from), Timestamp.from(to)}; }

    @Override
    public Map<String, Long> count(String tenantId, String actorId, Instant from, Instant to, Set<String> keys) {
        Map<String, Long> out = new HashMap<>();
        for (String k : keys) {
            Spec s = specs.get(k);
            if (s == null) continue;
            String expr = s.countDistinctPatients() ? "count(distinct " + s.patientColumn() + ")" : "count(*)";
            Long n = jdbc.queryForObject("select " + expr + s.filter(), Long.class, args(tenantId, actorId, from, to));
            out.put(k, n == null ? 0L : n);
        }
        return out;
    }

    @Override
    public Set<String> patients(String tenantId, String actorId, Instant from, Instant to, Set<String> keys) {
        Set<String> out = new HashSet<>();
        Set<String> seen = new HashSet<>();
        for (String k : keys) {
            Spec s = specs.get(k);
            if (s == null || s.patientColumn() == null) continue;
            if (!seen.add(s.table() + "|" + s.actorColumn() + "|" + s.timeColumn() + "|" + s.where() + "|" + s.patientColumn())) continue;
            out.addAll(jdbc.queryForList("select distinct " + s.patientColumn() + s.filter() + " and " + s.patientColumn() + " is not null", String.class, args(tenantId, actorId, from, to)));
        }
        return out;
    }

    @Override
    public Set<LocalDate> activeDays(String tenantId, String actorId, Instant from, Instant to, ZoneId zone, Set<String> keys) {
        Set<LocalDate> out = new HashSet<>();
        for (String k : keys) {
            Spec s = specs.get(k);
            if (s == null) continue;
            Object[] a = args(tenantId, actorId, from, to);
            Object[] all = new Object[a.length + 1];
            all[0] = zone.getId();
            System.arraycopy(a, 0, all, 1, a.length);
            out.addAll(jdbc.query("select distinct (" + s.timeColumn() + " at time zone ?)::date" + s.filter(), (rs, i) -> rs.getDate(1).toLocalDate(), all));
        }
        return out;
    }
}
