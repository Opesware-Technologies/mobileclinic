package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.DispenseConsumer;
import com.opeshealth.orders_medication.application.DispenseFeed;
import com.opeshealth.orders_medication.application.StockEvents;
import com.opeshealth.orders_medication.application.StockRepository;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.OutboxReader;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcOutboxReader;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class OrdersMedicationConfig {
    @Bean @ConditionalOnMissingBean Clock ordersClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys ordersIdempotencyKeys(JdbcTemplate jdbc) { return new JdbcIdempotencyKeys(jdbc); }
    @Bean @ConditionalOnMissingBean(OutboxReader.class) OutboxReader outboxReader(TenantScopedTransactions tx, JdbcTemplate jdbc) { return new JdbcOutboxReader(tx, jdbc); }
    @Bean @ConditionalOnMissingBean(com.opeshealth.platform.application.migration.MigrationRuns.class)
    com.opeshealth.platform.application.migration.MigrationRuns migrationRuns(JdbcTemplate jdbc) { return new com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns(jdbc); }

    @Bean
    com.opeshealth.orders_medication.application.StockMigrationService stockMigrationService(TenantScopedTransactions tx, StockRepository repo, StockEvents events,
            com.opeshealth.platform.application.migration.MigrationRuns runs, Clock clock) {
        return new com.opeshealth.orders_medication.application.StockMigrationService(tx, repo, events, runs, clock);
    }

    @Bean StockRepository stockRepository(JdbcTemplate jdbc) { return new JdbcStockRepository(jdbc); }
    @Bean StockEvents stockEvents(JdbcTemplate jdbc) { return new OutboxStockEvents(jdbc); }
    @Bean DispenseFeed dispenseFeed(OutboxReader outbox, JsonMapper mapper) { return new OutboxDispenseFeed(outbox, mapper); }

    @Bean
    StockService stockService(TenantScopedTransactions tx, StockRepository repo, StockEvents events, IdempotencyKeys idem, Clock clock) { return new StockService(tx, repo, events, idem, clock); }

    @Bean
    @ConditionalOnProperty(name = "opes.jobs.enabled", havingValue = "true")
    com.opeshealth.orders_medication.application.DispenseJob dispenseJob(DispenseConsumer consumer, com.opeshealth.platform.application.TenantFeatureFlags flags,
            @org.springframework.beans.factory.annotation.Value("${opes.jobs.batch-size:100}") int batchSize) {
        return new com.opeshealth.orders_medication.application.DispenseJob(consumer, flags, batchSize);
    }

    @Bean
    DispenseConsumer dispenseConsumer(TenantScopedTransactions tx, StockRepository repo, DispenseFeed feed, StockEvents events) { return new DispenseConsumer(tx, repo, feed, events); }
}
