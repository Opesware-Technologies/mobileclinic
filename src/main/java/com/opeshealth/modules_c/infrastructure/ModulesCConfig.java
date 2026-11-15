package com.opeshealth.modules_c.infrastructure;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.modules_c.application.ModulesCEvents;
import com.opeshealth.modules_c.application.ModulesCRepository;
import com.opeshealth.modules_c.application.ModulesCService;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ModulesCConfig {
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.AuditRecorder auditRecorder;

    @Bean @ConditionalOnMissingBean Clock modulesCClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys modulesCIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean ModulesCRepository modulesCRepository(JdbcTemplate jdbc) { return new JdbcModulesCRepository(jdbc); }
    @Bean ModulesCEvents modulesCEvents(JdbcTemplate jdbc) { return new OutboxModulesCEvents(jdbc); }

    @Bean
    ModulesCService modulesCService(TenantScopedTransactions tx, ModulesCRepository repo, ModulesCEvents events, IdempotencyKeys idem, Clock clock) {
        return new ModulesCService(tx, repo, events, idem, clock).withAudit(auditRecorder);
    }
}
