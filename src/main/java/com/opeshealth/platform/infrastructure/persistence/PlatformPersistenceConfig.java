package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.TenantScopedTransactions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration
public class PlatformPersistenceConfig {

    @Bean
    TenantScopedTransactions tenantScopedTransactions(PlatformTransactionManager tm, JdbcTemplate jdbcTemplate) {
        return new RlsTenantScopedTransactions(tm, jdbcTemplate);
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.sync.enabled", havingValue = "true")
    com.opeshealth.platform.application.SyncService syncService(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.EntitySyncHandler> handlers) {
        return new com.opeshealth.platform.application.SyncService(
                tx, jdbcTemplate, com.opeshealth.platform.application.SyncService.DEFAULT_REVIEW_ENTITIES, 100, handlers.orderedStream().toList());
    }

    @Bean
    com.opeshealth.platform.application.TenantFeatureFlags tenantFeatureFlags(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate) {
        return new JdbcTenantFeatureFlags(tx, jdbcTemplate);
    }

    @Bean
    com.opeshealth.platform.application.DocumentStore documentStore(TenantScopedTransactions tx, JdbcTemplate jdbcTemplate) {
        return new com.opeshealth.platform.application.DocumentStore(tx, jdbcTemplate);
    }
}
