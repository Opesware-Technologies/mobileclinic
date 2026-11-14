package com.opeshealth.analytics_ai.infrastructure;

import com.opeshealth.analytics_ai.application.AiPorts.AiAuditPort;
import com.opeshealth.analytics_ai.application.AiPorts.AiDecisionRow;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcAiAudit implements AiAuditPort {
    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;

    public JdbcAiAudit(TenantScopedTransactions tx, JdbcTemplate jdbc) {
        this.tx = tx;
        this.jdbc = jdbc;
    }

    private TenantContext sys(String tenantId) {
        return new TenantContext(tenantId, Set.of("*"), "system", Set.of(), false);
    }

    @Override
    public UUID recordRequest(String tenantId, String facilityId, String actorId, String model, String requestHash,
                              int redactionCount, String responseHash) {
        UUID id = UUID.randomUUID();
        tx.execute(sys(tenantId), () -> jdbc.update(
                "insert into analytics_ai.ai_decision_audit_log (audit_id, tenant_id, facility_id, actor_id, model, "
                        + "request_hash, redaction_count, response_hash) values (?,?,?,?,?,?,?,?)",
                id, tenantId, facilityId, actorId, model, requestHash, redactionCount, responseHash));
        return id;
    }

    @Override
    public void recordHumanDecision(String tenantId, UUID auditId, String decision, String decidedBy) {
        int n = tx.execute(sys(tenantId), () -> jdbc.update(
                "update analytics_ai.ai_decision_audit_log set human_decision = ?, decided_by = ?, decided_at = now() "
                        + "where audit_id = ? and human_decision = 'PENDING_HUMAN_REVIEW'",
                decision, decidedBy, auditId));
        if (n != 1) throw new IllegalStateException("no pending AI audit row to decide");
    }

    private static final String COLS = "audit_id, facility_id, actor_id, model, request_hash, redaction_count, response_hash, human_decision, decided_by, decided_at, created_at";
    private static final org.springframework.jdbc.core.RowMapper<AiDecisionRow> MAP = (rs, i) -> new AiDecisionRow(rs.getObject("audit_id", UUID.class), rs.getString("facility_id"), rs.getString("actor_id"),
            rs.getString("model"), rs.getString("request_hash"), rs.getInt("redaction_count"), rs.getString("response_hash"), rs.getString("human_decision"), rs.getString("decided_by"),
            rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant(), rs.getTimestamp("created_at").toInstant());

    @Override
    public Optional<AiDecisionRow> find(String tenantId, UUID auditId) {
        return tx.execute(sys(tenantId), () -> jdbc.query("select " + COLS + " from analytics_ai.ai_decision_audit_log where tenant_id = ? and audit_id = ?", MAP, tenantId, auditId).stream().findFirst());
    }

    @Override
    public List<AiDecisionRow> list(String tenantId, String humanDecision, Instant before, UUID beforeId, int limit) {
        return tx.execute(sys(tenantId), () -> jdbc.query("select " + COLS + " from analytics_ai.ai_decision_audit_log where tenant_id = ? and (?::text is null or human_decision = ?) "
                + "and (?::timestamptz is null or (created_at, audit_id) < (?::timestamptz, ?::uuid)) order by created_at desc, audit_id desc limit ?", MAP, tenantId, humanDecision, humanDecision,
                before == null ? null : Timestamp.from(before), before == null ? null : Timestamp.from(before), beforeId == null ? null : beforeId.toString(), limit));
    }
}
