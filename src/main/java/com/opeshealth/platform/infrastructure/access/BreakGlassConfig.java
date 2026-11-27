package com.opeshealth.platform.infrastructure.access;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.access.BreakGlassService;
import com.opeshealth.platform.application.access.ClinicalAccessPolicy;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import java.time.Clock;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Wires break-glass and THE clinical access policy every clinical module receives (kernel, no feature flag: an admin without a session is simply refused,
 * which is the safe state). Not conditional on opes.api.v1.enabled, so the services that take the policy always find it.
 */
@Configuration
public class BreakGlassConfig {
    @Bean
    BreakGlassService breakGlassService(TenantScopedTransactions tx, JdbcTemplate jdbc, org.springframework.beans.factory.ObjectProvider<AuditRecorder> audit,
                                        org.springframework.beans.factory.ObjectProvider<Clock> clock) {
        // the audit recorder and the clock beans live in the API configuration (opes.api.v1.enabled); this kernel bean must start without them
        return new BreakGlassService(tx, new JdbcBreakGlassStore(jdbc), new JdbcIdempotencyKeys(jdbc), outbox(jdbc), audit.getIfAvailable(() -> AuditRecorder.NONE),
                clock.getIfAvailable(Clock::systemUTC));
    }

    /** Outbox adapter over platform.outbox_events (caller's transaction); ids only. */
    static BreakGlassService.Events outbox(JdbcTemplate jdbc) {
        return (ctx, facilityId, id, type, payload) -> jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, 'break_glass_session', ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, id, type, payload);
    }
}
