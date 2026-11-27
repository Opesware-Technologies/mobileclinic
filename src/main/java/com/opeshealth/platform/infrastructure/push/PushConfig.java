package com.opeshealth.platform.infrastructure.push;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.push.PushDeviceService;
import com.opeshealth.platform.application.push.PushNotificationSender;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.push.StaffNotificationJob;
import com.opeshealth.platform.application.push.StaffNotificationProducer;
import com.opeshealth.platform.application.push.StaffNotificationService;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires push-device registration (flag api.mobile_practitioner). The sender is a stub that delivers nothing until a real Expo adapter is chosen (owner decision). */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PushConfig {
    /** Expo adapter only when opes.push.expo.enabled=true; the optional access token comes from configuration (environment), never from code. */
    @Bean @ConditionalOnMissingBean(PushNotificationSender.class)
    PushNotificationSender pushNotificationSender(@Value("${opes.push.expo.enabled:false}") boolean enabled, @Value("${opes.push.expo.access-token:}") String accessToken,
                                                  @Value("${opes.push.expo.max-attempts:3}") int attempts, @Value("${opes.push.expo.backoff-millis:500}") long backoff,
                                                  @Value("${opes.push.ios-critical-entitlement:false}") boolean iosCriticalEntitlement) {
        if (!enabled) return (tenantId, tokens, messageKey) -> PushNotificationSender.Outcome.of(PushNotificationSender.Result.NOT_CONFIGURED);
        return new ExpoPushNotificationSender(ExpoPushNotificationSender.http(accessToken), attempts, backoff, Thread::sleep, iosCriticalEntitlement);
    }

    @Bean
    StaffNotificationProducer staffNotificationProducer(TenantScopedTransactions tx, JdbcTemplate jdbc, StaffNotificationService feed, Clock clock,
                                                        @Value("${opes.notifications.outbox-lookback-seconds:600}") long lookback) {
        JdbcNotificationSources sources = new JdbcNotificationSources(jdbc);
        return new StaffNotificationProducer(tx, sources, sources, new JdbcStaffNotificationRepository(jdbc), feed, clock, lookback);
    }

    @Bean @ConditionalOnProperty(name = "opes.jobs.enabled", havingValue = "true")
    StaffNotificationJob staffNotificationJob(StaffNotificationProducer producer, TenantFeatureFlags flags, @Value("${opes.jobs.batch-size:100}") int batch) {
        return new StaffNotificationJob(producer, flags, batch);
    }

    @Bean
    com.opeshealth.platform.application.telemetry.ClientTelemetryService clientTelemetryService(TenantScopedTransactions tx, JdbcTemplate jdbc, AuditRecorder audit, Clock clock,
            @org.springframework.beans.factory.annotation.Value("${opes.telemetry.rate-per-hour:120}") int perHour) {
        var limiter = new com.opeshealth.platform.application.ratelimit.RateLimiter("client_telemetry", com.opeshealth.platform.application.ratelimit.RateLimiter.Config.of(Math.max(1, perHour), 3600), clock);
        return new com.opeshealth.platform.application.telemetry.ClientTelemetryService(tx, jdbc, clock, limiter).withAudit(audit);
    }

    @Bean
    PushDeviceService pushDeviceService(TenantScopedTransactions tx, JdbcTemplate jdbc, AuditRecorder audit, PushNotificationSender sender, Clock clock) {
        return new PushDeviceService(tx, new JdbcPushDeviceRepository(jdbc), outbox(jdbc), audit, sender, clock);
    }

    @Bean
    StaffNotificationService staffNotificationService(TenantScopedTransactions tx, JdbcTemplate jdbc, PushNotificationSender sender, Clock clock) {
        return new StaffNotificationService(tx, new JdbcStaffNotificationRepository(jdbc), new JdbcPushDeviceRepository(jdbc), sender, clock);
    }

    /** Outbox adapter over platform.outbox_events (caller's transaction); ids only. */
    public static PushDeviceService.Events outbox(JdbcTemplate jdbc) {
        return (ctx, id, type, payload) -> jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, null, 'push_device', ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), id, type, payload);
    }
}
