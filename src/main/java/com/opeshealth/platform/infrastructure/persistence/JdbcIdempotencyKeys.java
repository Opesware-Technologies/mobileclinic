package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.OpesMetrics;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcIdempotencyKeys implements IdempotencyKeys {
    private final JdbcTemplate jdbc;
    private final OpesMetrics metrics;

    public JdbcIdempotencyKeys(JdbcTemplate jdbc) { this(jdbc, OpesMetrics.NOOP); }

    /** With metrics (D270): each found prior result counts as an idempotency replay (untagged). */
    public JdbcIdempotencyKeys(JdbcTemplate jdbc, OpesMetrics metrics) {
        this.jdbc = jdbc;
        this.metrics = metrics == null ? OpesMetrics.NOOP : metrics;
    }

    @Override
    public Optional<Prior> find(String tenantId, String key) {
        Optional<Prior> prior = jdbc.query("select request_hash, response_body->>'id' from platform.idempotency_keys where tenant_id = ? and idempotency_key = ?",
                (rs, i) -> new Prior(rs.getString(1), rs.getString(2)), tenantId, key).stream().findFirst();
        if (prior.isPresent()) metrics.idempotencyReplay();
        return prior;
    }

    @Override
    public void remember(String tenantId, String key, String requestHash, String resultId) {
        jdbc.update("insert into platform.idempotency_keys (tenant_id, idempotency_key, request_hash, response_status, response_body) values (?, ?, ?, 201, ?::jsonb)",
                tenantId, key, requestHash, "{\"id\":\"" + resultId + "\"}");
    }
}
