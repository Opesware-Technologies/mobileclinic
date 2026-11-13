package com.opeshealth.analytics_ai.infrastructure;

import com.opeshealth.analytics_ai.application.AiPorts.AiAuditPort;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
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
}
