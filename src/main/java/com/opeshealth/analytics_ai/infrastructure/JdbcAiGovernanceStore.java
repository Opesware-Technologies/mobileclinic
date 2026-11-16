package com.opeshealth.analytics_ai.infrastructure;

import com.opeshealth.analytics_ai.application.AiGovernanceService.Decision;
import com.opeshealth.analytics_ai.application.AiGovernanceService.Monitoring;
import com.opeshealth.analytics_ai.application.AiGovernanceService.Page;
import com.opeshealth.analytics_ai.application.AiGovernanceService.Store;
import com.opeshealth.platform.application.DocumentStoreException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Runs inside the caller's tenant transaction (forced RLS); tenant_id is also always in the predicate. */
public class JdbcAiGovernanceStore implements Store {
    private final JdbcTemplate jdbc;

    public JdbcAiGovernanceStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static final String DCOLS = "decision_id, facility_id, suggestion_ref, decision, edited_text, reason, signoff_reference, decided_by, created_at, request_hash";
    private static final RowMapper<Decision> DMAP = (rs, i) -> new Decision(rs.getObject("decision_id", UUID.class), rs.getString("facility_id"), rs.getString("suggestion_ref"), rs.getString("decision"),
            rs.getString("edited_text"), rs.getString("reason"), rs.getString("signoff_reference"), rs.getString("decided_by"), rs.getTimestamp("created_at").toInstant(), rs.getString("request_hash"));
    private static final String MCOLS = "record_id, facility_id, model_name, model_version, metric_name, metric_value, sample_size, period_start, period_end, notes, recorded_by, created_at, request_hash";
    private static final RowMapper<Monitoring> MMAP = (rs, i) -> new Monitoring(rs.getObject("record_id", UUID.class), rs.getString("facility_id"), rs.getString("model_name"), rs.getString("model_version"),
            rs.getString("metric_name"), rs.getBigDecimal("metric_value"), (Integer) rs.getObject("sample_size"), rs.getObject("period_start", java.time.LocalDate.class), rs.getObject("period_end", java.time.LocalDate.class),
            rs.getString("notes"), rs.getString("recorded_by"), rs.getTimestamp("created_at").toInstant(), rs.getString("request_hash"));

    @Override public Optional<Decision> findDecisionByKey(String tenantId, String key) {
        return jdbc.query("select " + DCOLS + " from analytics_ai.ai_services_decision where tenant_id = ? and idempotency_key = ?", DMAP, tenantId, key).stream().findFirst();
    }
    @Override public void insert(String tenantId, String key, Decision d) {
        jdbc.update("insert into analytics_ai.ai_services_decision (decision_id, tenant_id, facility_id, suggestion_ref, decision, edited_text, reason, signoff_reference, decided_by, idempotency_key, request_hash, created_at) "
                + "values (?,?,?,?,?,?,?,?,?,?,?,?)", d.id(), tenantId, d.facilityId(), d.suggestionRef(), d.decision(), d.editedText(), d.reason(), d.signoffReference(), d.decidedBy(), key, d.requestHash(), Timestamp.from(d.createdAt()));
    }
    @Override public Optional<Decision> findDecision(String tenantId, UUID id) {
        return jdbc.query("select " + DCOLS + " from analytics_ai.ai_services_decision where tenant_id = ? and decision_id = ?", DMAP, tenantId, id).stream().findFirst();
    }
    @Override public Page<Decision> listDecisions(String tenantId, String suggestionRef, String cursor, int limit) {
        Object[] c = cursor(cursor);
        List<Decision> rows = new ArrayList<>(jdbc.query("select " + DCOLS + " from analytics_ai.ai_services_decision where tenant_id = ? and (?::text is null or suggestion_ref = ?) "
                + "and (?::timestamptz is null or (created_at, decision_id) < (?::timestamptz, ?::uuid)) order by created_at desc, decision_id desc limit ?", DMAP, tenantId, suggestionRef, suggestionRef, c[0], c[0], c[1], limit + 1));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); next = rows.get(limit - 1).createdAt() + "|" + rows.get(limit - 1).id(); }
        return new Page<>(rows, next);
    }
    @Override public Optional<Monitoring> findMonitoringByKey(String tenantId, String key) {
        return jdbc.query("select " + MCOLS + " from analytics_ai.ai_services_monitoring where tenant_id = ? and idempotency_key = ?", MMAP, tenantId, key).stream().findFirst();
    }
    @Override public void insert(String tenantId, String key, Monitoring m) {
        jdbc.update("insert into analytics_ai.ai_services_monitoring (record_id, tenant_id, facility_id, model_name, model_version, metric_name, metric_value, sample_size, period_start, period_end, notes, recorded_by, idempotency_key, request_hash, created_at) "
                + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", m.id(), tenantId, m.facilityId(), m.modelName(), m.modelVersion(), m.metricName(), m.metricValue(), m.sampleSize(), m.periodStart(), m.periodEnd(), m.notes(), m.recordedBy(), key, m.requestHash(), Timestamp.from(m.createdAt()));
    }
    @Override public Page<Monitoring> listMonitoring(String tenantId, String cursor, int limit) {
        Object[] c = cursor(cursor);
        List<Monitoring> rows = new ArrayList<>(jdbc.query("select " + MCOLS + " from analytics_ai.ai_services_monitoring where tenant_id = ? "
                + "and (?::timestamptz is null or (created_at, record_id) < (?::timestamptz, ?::uuid)) order by created_at desc, record_id desc limit ?", MMAP, tenantId, c[0], c[0], c[1], limit + 1));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); next = rows.get(limit - 1).createdAt() + "|" + rows.get(limit - 1).id(); }
        return new Page<>(rows, next);
    }

    private static Object[] cursor(String cursor) {
        if (cursor == null) return new Object[] {null, null};
        try { int bar = cursor.indexOf('|'); return new Object[] {Timestamp.from(Instant.parse(cursor.substring(0, bar))), UUID.fromString(cursor.substring(bar + 1)).toString()}; }
        catch (RuntimeException e) { throw new DocumentStoreException(DocumentStoreException.Kind.INVALID, "invalid cursor"); }
    }
}
