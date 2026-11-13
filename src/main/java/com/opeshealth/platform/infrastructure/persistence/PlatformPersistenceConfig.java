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
}
