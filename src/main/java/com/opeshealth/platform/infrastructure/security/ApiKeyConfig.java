package com.opeshealth.platform.infrastructure.security;

import com.opeshealth.platform.application.ApiKeyAdminService;
import com.opeshealth.platform.application.ApiKeyGateway;
import com.opeshealth.platform.application.ApiKeyProperties;
import com.opeshealth.platform.application.ApiKeyRepository;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TokenBucketRateLimiter;
import com.opeshealth.platform.infrastructure.persistence.JdbcApiKeyRepository;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** Platform flag opes.api-keys.enabled (default OFF): when off none of these beans, the filter or the endpoints exist. */
@Configuration
@ConditionalOnProperty(name = "opes.api-keys.enabled", havingValue = "true")
@EnableConfigurationProperties(ApiKeyProperties.class)
public class ApiKeyConfig {
    @Bean @ConditionalOnMissingBean Clock apiKeyClock() { return Clock.systemUTC(); }

    @Bean ApiKeyRepository apiKeyRepository(JdbcTemplate jdbc, PlatformTransactionManager tm) { return new JdbcApiKeyRepository(jdbc, tm); }

    @Bean TokenBucketRateLimiter apiKeyRateLimiter(Clock clock) { return new TokenBucketRateLimiter(clock); }

    @Bean
    ApiKeyGateway apiKeyGateway(ApiKeyRepository repo, TenantScopedTransactions tx, TenantFeatureFlags flags, ApiKeyProperties props, TokenBucketRateLimiter limiter, Clock clock) {
        return new ApiKeyGateway(repo, tx, flags, props, limiter, clock);
    }

    @Bean
    ApiKeyAdminService apiKeyAdminService(TenantScopedTransactions tx, ApiKeyRepository repo, ApiKeyProperties props, Clock clock) {
        return new ApiKeyAdminService(tx, repo, props, clock);
    }
}
