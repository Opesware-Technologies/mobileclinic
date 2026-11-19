package com.opeshealth.platform.infrastructure.push;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.push.PushDeviceService;
import com.opeshealth.platform.application.push.PushNotificationSender;
import java.time.Clock;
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
    @Bean @ConditionalOnMissingBean(PushNotificationSender.class)
    PushNotificationSender pushNotificationSender() { return (tenantId, tokens, messageKey) -> PushNotificationSender.Result.NOT_CONFIGURED; }

    @Bean
    PushDeviceService pushDeviceService(TenantScopedTransactions tx, JdbcTemplate jdbc, AuditRecorder audit, PushNotificationSender sender, Clock clock) {
        return new PushDeviceService(tx, new JdbcPushDeviceRepository(jdbc), outbox(jdbc), audit, sender, clock);
    }

    @Bean
    com.opeshealth.platform.application.push.StaffNotificationService staffNotificationService(TenantScopedTransactions tx, JdbcTemplate jdbc, PushNotificationSender sender, Clock clock) {
        return new com.opeshealth.platform.application.push.StaffNotificationService(tx, new JdbcStaffNotificationRepository(jdbc), new JdbcPushDeviceRepository(jdbc), sender, clock);
    }

    /** Outbox adapter over platform.outbox_events (caller's transaction); ids only. */
    public static PushDeviceService.Events outbox(JdbcTemplate jdbc) {
        return (ctx, id, type, payload) -> jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, null, 'push_device', ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), id, type, payload);
    }
}
