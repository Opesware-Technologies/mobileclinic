package com.opeshealth.public_health.infrastructure;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.public_health.application.AlertService;
import com.opeshealth.public_health.application.PublicHealthEvents;
import com.opeshealth.public_health.application.PublicHealthRepository;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PublicHealthConfig {
    @Bean @ConditionalOnMissingBean Clock publicHealthClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys publicHealthIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean PublicHealthRepository publicHealthRepository(JdbcTemplate jdbc) { return new JdbcPublicHealthRepository(jdbc); }
    @Bean PublicHealthEvents publicHealthEvents(JdbcTemplate jdbc) { return new OutboxPublicHealthEvents(jdbc); }

    @Bean
    AlertService alertService(TenantScopedTransactions tx, PublicHealthRepository repo, PublicHealthEvents events, IdempotencyKeys idem, Clock clock) {
        return new AlertService(tx, repo, events, idem, clock);
    }

    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.migration.MigrationRuns.class)
    com.opeshealth.platform.application.migration.MigrationRuns publicHealthMigrationRuns(JdbcTemplate jdbc) { return new com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns(jdbc); }

    @Bean
    com.opeshealth.public_health.application.AlertsMigrationService alertsMigrationService(TenantScopedTransactions tx, PublicHealthRepository repo, PublicHealthEvents events,
            com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.public_health.application.AlertsMigrationService(tx, repo, events, runs, clock);
    }
}
