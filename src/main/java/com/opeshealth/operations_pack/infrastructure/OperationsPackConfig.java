package com.opeshealth.operations_pack.infrastructure;

import com.opeshealth.operations_pack.application.OperationsPackService;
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
public class OperationsPackConfig {
    @Bean @ConditionalOnMissingBean Clock operationsPackClock() { return Clock.systemUTC(); }

    @Bean
    OperationsPackService operationsPackService(TenantScopedTransactions tx, JdbcTemplate jdbc, IdempotencyKeys idem, Clock clock, AuditRecorder auditRecorder) {
        return new OperationsPackService(tx, new JdbcOperationsPackRepository(jdbc), new OutboxOperationsPackEvents(jdbc), idem, clock).withAudit(auditRecorder);
    }
}
