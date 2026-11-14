package com.opeshealth.platform.infrastructure.messaging;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.WebhookDispatcher;
import com.opeshealth.platform.application.WebhookEventCatalogue;
import com.opeshealth.platform.application.WebhookPorts.SecretCipher;
import com.opeshealth.platform.application.WebhookPorts.TenantDirectory;
import com.opeshealth.platform.application.WebhookPorts.WebhookHttpClient;
import com.opeshealth.platform.application.WebhookPorts.WebhookRepository;
import com.opeshealth.platform.application.WebhookService;
import com.opeshealth.platform.domain.WebhookRetryPolicy;
import com.opeshealth.platform.domain.WebhookUrlPolicy;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcWebhookRepository;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Wiring of the outbound-webhook feature. The REST API exists when {@code opes.api.v1.enabled=true} and answers 404 per tenant until flag
 * {@code api.webhooks} is ON. The background delivery job exists ONLY when {@code opes.jobs.webhooks.enabled=true} (default OFF, never on in
 * the production profile until the owner enables it).
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WebhookConfig {
    @Bean @ConditionalOnMissingBean Clock webhookClock() { return Clock.systemUTC(); }
    @Bean @ConditionalOnMissingBean(IdempotencyKeys.class) IdempotencyKeys webhookIdempotencyKeys(JdbcTemplate jdbc, org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.OpesMetrics> metrics) { return new JdbcIdempotencyKeys(jdbc, metrics.getIfAvailable(() -> com.opeshealth.platform.application.OpesMetrics.NOOP)); }
    @Bean WebhookRepository webhookRepository(JdbcTemplate jdbc) { return new JdbcWebhookRepository(jdbc); }
    @Bean WebhookEventCatalogue webhookEventCatalogue() { return WebhookEventCatalogue.fromClasspath(); }

    @Bean
    SecretCipher webhookSecretCipher(@Value("${opes.webhooks.secret-key:}") String key) {
        return key == null || key.isBlank() ? AesGcmSecretCipher.unconfigured() : new AesGcmSecretCipher(key);
    }

    @Bean
    WebhookUrlPolicy webhookUrlPolicy() { return new WebhookUrlPolicy((WebhookUrlPolicy.HostResolver) InetAddress::getAllByName); }

    @Bean
    WebhookService webhookService(TenantScopedTransactions tx, WebhookRepository repo, WebhookUrlPolicy policy, SecretCipher cipher, WebhookEventCatalogue catalogue, IdempotencyKeys idem, Clock clock) {
        return new WebhookService(tx, repo, policy, cipher, catalogue, idem, clock);
    }

    @Bean
    @ConditionalOnProperty(name = "opes.jobs.webhooks.enabled", havingValue = "true")
    WebhookHttpClient webhookHttpClient() { return new JdkWebhookHttpClient(); }

    @Bean
    @ConditionalOnProperty(name = "opes.jobs.webhooks.enabled", havingValue = "true")
    WebhookDispatcher webhookDispatcher(TenantScopedTransactions tx, WebhookRepository repo, WebhookHttpClient http, SecretCipher cipher, WebhookUrlPolicy policy,
            TenantFeatureFlags flags, Clock clock,
            @Value("${opes.webhooks.retry-max-attempts:8}") int maxAttempts, @Value("${opes.webhooks.retry-base-seconds:30}") long baseSeconds,
            @Value("${opes.webhooks.retry-max-seconds:21600}") long maxSeconds, @Value("${opes.webhooks.fan-out-lag-seconds:30}") long lagSeconds,
            @Value("${opes.webhooks.lease-seconds:300}") long leaseSeconds, @Value("${opes.webhooks.http-timeout-seconds:10}") long timeoutSeconds,
            @Value("${opes.webhooks.batch:50}") int batch, org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.OpesMetrics> metrics) {
        return new WebhookDispatcher(tx, repo, http, cipher, policy, new WebhookRetryPolicy(maxAttempts, Duration.ofSeconds(baseSeconds), Duration.ofSeconds(maxSeconds)),
                flags, clock, Duration.ofSeconds(lagSeconds), Duration.ofSeconds(leaseSeconds), Duration.ofSeconds(timeoutSeconds), batch,
                metrics.getIfAvailable(() -> com.opeshealth.platform.application.OpesMetrics.NOOP));
    }

    /** Tenants served by the worker: configuration list (control-plane placeholder; RLS prevents the worker from discovering tenants itself). */
    @Bean
    @ConditionalOnProperty(name = "opes.jobs.webhooks.enabled", havingValue = "true")
    TenantDirectory webhookTenantDirectory(@Value("${opes.webhooks.worker.tenant-ids:}") String ids) {
        List<String> list = Arrays.stream(ids.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        return () -> list;
    }

    @Bean
    @ConditionalOnProperty(name = "opes.jobs.webhooks.enabled", havingValue = "true")
    WebhookDeliveryJob webhookDeliveryJob(WebhookDispatcher dispatcher, TenantDirectory tenants) { return new WebhookDeliveryJob(dispatcher, tenants); }
}
