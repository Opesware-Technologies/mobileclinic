package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.IdempotencyKeys;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcIdempotencyKeys implements IdempotencyKeys {
    private final JdbcTemplate jdbc;

    public JdbcIdempotencyKeys(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<Prior> find(String tenantId, String key) {
        return jdbc.query("select request_hash, response_body->>'id' from platform.idempotency_keys where tenant_id = ? and idempotency_key = ?",
                (rs, i) -> new Prior(rs.getString(1), rs.getString(2)), tenantId, key).stream().findFirst();
    }

    @Override
    public void remember(String tenantId, String key, String requestHash, String resultId) {
        jdbc.update("insert into platform.idempotency_keys (tenant_id, idempotency_key, request_hash, response_status, response_body) values (?, ?, ?, 201, ?::jsonb)",
                tenantId, key, requestHash, "{\"id\":\"" + resultId + "\"}");
    }
}
