package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.him.HimRepository;
import com.opeshealth.governance.domain.him.Him.*;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter of the health-information tables. RLS comes from the surrounding tenant transaction; the tenant is also in every predicate. */
public class JdbcHimRepository implements HimRepository {
    private static final String RULE = "record_class, label_en, label_fr, retention_years, authority_ref, active, updated_by, updated_at, version";
    private static final String CHART = "id, facility_id, patient_id, record_class, closed_on, retention_due, rule_version, location, status, destroyed_at, destroyed_by, authorised_by, certificate_ref, created_by, created_at, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcHimRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static Rule rule(ResultSet rs, int n) throws SQLException {
        return new Rule(rs.getString("record_class"), rs.getString("label_en"), rs.getString("label_fr"), rs.getInt("retention_years"), rs.getString("authority_ref"), rs.getBoolean("active"), rs.getString("updated_by"),
                ts(rs, "updated_at"), rs.getLong("version"));
    }

    private static Chart chart(ResultSet rs, int n) throws SQLException {
        return new Chart(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("record_class"), rs.getDate("closed_on").toLocalDate(), rs.getDate("retention_due").toLocalDate(),
                rs.getLong("rule_version"), rs.getString("location"), Status.fromDb(rs.getString("status")), ts(rs, "destroyed_at"), rs.getString("destroyed_by"), rs.getString("authorised_by"),
                rs.getString("certificate_ref"), rs.getString("created_by"), ts(rs, "created_at"), ts(rs, "updated_at"), rs.getLong("version"));
    }

    private static void facilityPredicate(StringBuilder sql, List<Object> args, Set<String> facilities) {
        if (facilities.contains(TenantContext.ALL_FACILITIES)) return;
        if (facilities.isEmpty()) { sql.append(" and false"); return; }
        sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(facilities.size(), "?"))).append(")");
        args.addAll(facilities);
    }

    @Override
    public List<Rule> rules(String t) {
        return jdbc.query("select " + RULE + " from governance.him_retention_rule where tenant_id = ? order by record_class limit 200", JdbcHimRepository::rule, t);
    }

    @Override
    public Optional<Rule> rule(String t, String cls, boolean forUpdate) {
        if (cls == null) return Optional.empty();
        return jdbc.query("select " + RULE + " from governance.him_retention_rule where tenant_id = ? and record_class = ?" + (forUpdate ? " for update" : ""), JdbcHimRepository::rule, t, cls).stream().findFirst();
    }

    @Override
    public void insertRule(String t, Rule r) {
        jdbc.update("insert into governance.him_retention_rule (tenant_id, record_class, label_en, label_fr, retention_years, authority_ref, active, updated_by, updated_at, version) values (?,?,?,?,?,?,?,?,?,?)",
                t, r.recordClass(), r.labelEn(), r.labelFr(), r.retentionYears(), r.authorityRef(), r.active(), r.updatedBy(), ts(r.updatedAt()), r.version());
    }

    @Override
    public boolean updateRule(String t, Rule n, long expected) {
        return jdbc.update("update governance.him_retention_rule set label_en=?, label_fr=?, retention_years=?, authority_ref=?, active=?, updated_by=?, updated_at=?, version=? where tenant_id=? and record_class=? and version=?",
                n.labelEn(), n.labelFr(), n.retentionYears(), n.authorityRef(), n.active(), n.updatedBy(), ts(n.updatedAt()), n.version(), t, n.recordClass(), expected) == 1;
    }

    @Override
    public void insertRuleHistory(String t, Rule r) {
        jdbc.update("insert into governance.him_retention_rule_history (tenant_id, record_class, version, retention_years, authority_ref, active, changed_by, changed_at) values (?,?,?,?,?,?,?,?)",
                t, r.recordClass(), r.version(), r.retentionYears(), r.authorityRef(), r.active(), r.updatedBy(), ts(r.updatedAt()));
    }

    @Override
    public void insertChart(String t, Chart c) {
        jdbc.update("insert into governance.him_chart (tenant_id, id, facility_id, patient_id, record_class, closed_on, retention_due, rule_version, location, status, created_by, created_at, updated_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, c.id(), c.facilityId(), c.patientId(), c.recordClass(), Date.valueOf(c.closedOn()), Date.valueOf(c.retentionDue()), c.ruleVersion(), c.location(), c.status().db(), c.createdBy(), ts(c.createdAt()), ts(c.updatedAt()), c.version());
    }

    @Override
    public Optional<Chart> findChart(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + CHART + " from governance.him_chart where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcHimRepository::chart, t, id).stream().findFirst();
    }

    @Override
    public boolean updateChart(String t, Chart n, long expected) {
        return jdbc.update("update governance.him_chart set location=?, status=?, destroyed_at=?, destroyed_by=?, authorised_by=?, certificate_ref=?, updated_at=?, version=version+1 where tenant_id=? and id=? and version=?",
                n.location(), n.status().db(), ts(n.destroyedAt()), n.destroyedBy(), n.authorisedBy(), n.certificateRef(), ts(n.updatedAt()), t, n.id(), expected) == 1;
    }

    @Override
    public Page pageCharts(String t, Status status, Set<String> facilities, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + CHART + " from governance.him_chart where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        facilityPredicate(sql, args, facilities);
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                args.add(Timestamp.from(Instant.parse(c[0])));
                args.add(c[1]);
            } catch (RuntimeException e) {
                throw new Failure(Failure.Kind.INVALID, "invalid cursor");
            }
            sql.append(" and (created_at, id) < (?, ?)");
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Chart> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcHimRepository::chart, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Chart last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }

    @Override
    public List<Chart> destructionDue(String t, LocalDate asOf, Set<String> facilities, int limit) {
        StringBuilder sql = new StringBuilder("select " + CHART + " from governance.him_chart where tenant_id = ? and status = 'filed' and retention_due <= ?");
        List<Object> args = new ArrayList<>(List.of(t, Date.valueOf(asOf)));
        facilityPredicate(sql, args, facilities);
        sql.append(" order by retention_due, id limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), JdbcHimRepository::chart, args.toArray());
    }

    @Override
    public void insertMovement(String t, Movement m) {
        jdbc.update("insert into governance.him_chart_movement (tenant_id, id, chart_id, movement, party, reason, moved_by, moved_at) values (?,?,?,?,?,?,?,?)", t, m.id(), m.chartId(), m.movement(), m.party(), m.reason(), m.movedBy(), ts(m.movedAt()));
    }

    @Override
    public List<Movement> movements(String t, String chartId) {
        return jdbc.query("select id, chart_id, movement, party, reason, moved_by, moved_at from governance.him_chart_movement where tenant_id = ? and chart_id = ? order by moved_at, id limit 500",
                (rs, n) -> new Movement(rs.getString("id"), rs.getString("chart_id"), rs.getString("movement"), rs.getString("party"), rs.getString("reason"), rs.getString("moved_by"), ts(rs, "moved_at")), t, chartId);
    }
}
