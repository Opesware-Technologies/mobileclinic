package com.opeshealth.platform.infrastructure.workspace;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.workspace.WorkspaceService;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import java.time.Clock;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires services-based workspaces (kernel, no feature flag: it only decides what clients show). */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WorkspaceConfig {
    @Bean
    WorkspaceService workspaceService(TenantScopedTransactions tx, JdbcTemplate jdbc, AuditRecorder audit, Clock clock) {
        return new WorkspaceService(tx, new JdbcWorkspaceRepository(jdbc), new JdbcIdempotencyKeys(jdbc), outbox(jdbc), audit, clock);
    }

    /** Outbox adapter over platform.outbox_events (caller's transaction); ids only. */
    public static WorkspaceService.Events outbox(JdbcTemplate jdbc) {
        return (ctx, facilityId, type, payload) -> jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, 'facility', ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, facilityId, type, payload);
    }
}
