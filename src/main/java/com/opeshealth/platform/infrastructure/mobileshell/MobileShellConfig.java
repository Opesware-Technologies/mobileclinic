package com.opeshealth.platform.infrastructure.mobileshell;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.mobileshell.MobileShellService;
import java.time.Clock;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires the mobile app shell. Policy versions and URLs are configuration (owner publishes a new version => every user is asked again). */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MobileShellConfig {
    @Bean
    MobileShellService mobileShellService(TenantScopedTransactions tx, JdbcTemplate jdbc, AuditRecorder audit, Clock clock,
            @Value("${opes.mobile.policy.staff-version:2026-11-01}") String staffVersion, @Value("${opes.mobile.policy.patient-version:2026-11-01}") String patientVersion,
            @Value("${opes.mobile.policy.staff-url:https://medicabria.com/legal/staff-privacy}") String staffUrl,
            @Value("${opes.mobile.policy.patient-url:https://medicabria.com/legal/patient-privacy}") String patientUrl) {
        return new MobileShellService(tx, new JdbcMobileShellRepository(jdbc), new com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys(jdbc), outbox(jdbc), audit,
                new MobileShellService.Versions(staffVersion, patientVersion, staffUrl, patientUrl), clock);
    }

    /** Outbox adapter over platform.outbox_events (caller's transaction); ids only. */
    public static MobileShellService.Events outbox(JdbcTemplate jdbc) {
        return (ctx, type, id, event, payload) -> jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, null, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), type, id, event, payload);
    }
}
