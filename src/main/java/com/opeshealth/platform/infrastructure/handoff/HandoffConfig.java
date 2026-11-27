package com.opeshealth.platform.infrastructure.handoff;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.handoff.HandoffResources;
import com.opeshealth.platform.application.handoff.HandoffService;
import com.opeshealth.platform.application.ratelimit.RateLimiter;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Wires "Continue on another device" (flag api.mobile_practitioner). Lifetimes and rate limits are configuration (opes.handoff.*), not code:
 * code 120 s, link up to 12 h, transfer 5 min, 5 pairings / 10 min / user, 10 claims / min / IP by default.
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class HandoffConfig {
    @Bean
    HandoffService handoffService(TenantScopedTransactions tx, JdbcTemplate jdbc, ObjectProvider<HandoffResources> resources, IdempotencyKeys idem, AuditRecorder audit, Clock clock,
                                  @Value("${opes.handoff.code-ttl-seconds:120}") long codeTtl, @Value("${opes.handoff.link-ttl-hours:12}") long linkTtl,
                                  @Value("${opes.handoff.transfer-ttl-seconds:300}") long transferTtl,
                                  @Value("${opes.handoff.pairings-per-window:5}") int pairings, @Value("${opes.handoff.pairing-window-seconds:600}") long pairingWindow,
                                  @Value("${opes.handoff.claims-per-minute-per-ip:10}") int claims) {
        var settings = new HandoffService.Settings(Duration.ofSeconds(Math.max(30, codeTtl)), Duration.ofHours(Math.max(1, Math.min(linkTtl, 12))), Duration.ofSeconds(Math.max(30, transferTtl)));
        return new HandoffService(tx, new JdbcHandoffRepository(jdbc), resources.getIfAvailable(() -> HandoffResources.NONE), outbox(jdbc), idem, audit, clock, settings,
                new RateLimiter("handoff-pairing", RateLimiter.Config.of(pairings, pairingWindow), clock), new RateLimiter("handoff-claim", RateLimiter.Config.of(claims, 60), clock));
    }

    /** Outbox adapter over platform.outbox_events (caller's transaction); ids only. */
    public static HandoffService.Events outbox(JdbcTemplate jdbc) {
        return (ctx, facility, type, id, eventType, payload) -> jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) "
                + "values (?, ?, ?, ?, ?, ?, ?::jsonb)", UUID.randomUUID(), ctx.tenantId(), facility, type, id, eventType, payload);
    }
}
