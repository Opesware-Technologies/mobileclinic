package com.opeshealth.registers.infrastructure;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.registers.application.RegistersEvents;
import com.opeshealth.registers.application.RegistersRepository;
import com.opeshealth.registers.application.RegistersService;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class RegistersConfig {
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.platform.application.AuditRecorder auditRecorder;

    @Bean @ConditionalOnMissingBean Clock registersClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys registersIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean RegistersRepository registersRepository(JdbcTemplate jdbc) { return new JdbcRegistersRepository(jdbc); }
    @Bean RegistersEvents registersEvents(JdbcTemplate jdbc) { return new OutboxRegistersEvents(jdbc); }

    @Bean
    RegistersService registersService(TenantScopedTransactions tx, RegistersRepository repo, RegistersEvents events, IdempotencyKeys idem, Clock clock) {
        return new RegistersService(tx, repo, events, idem, clock).withAudit(auditRecorder);
    }
}
