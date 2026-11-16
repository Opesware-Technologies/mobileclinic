package com.opeshealth.specialty_pack.infrastructure;

import com.opeshealth.specialty_pack.application.SpecialtyPackService;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class SpecialtyPackConfig {
    @Bean @ConditionalOnMissingBean Clock specialtyPackClock() { return Clock.systemUTC(); }

    @Bean
    SpecialtyPackService specialtyPackService(TenantScopedTransactions tx, JdbcTemplate jdbc, IdempotencyKeys idem, Clock clock, AuditRecorder auditRecorder) {
        return new SpecialtyPackService(tx, new JdbcSpecialtyPackRepository(jdbc), new OutboxSpecialtyPackEvents(jdbc), idem, clock).withAudit(auditRecorder);
    }
}
