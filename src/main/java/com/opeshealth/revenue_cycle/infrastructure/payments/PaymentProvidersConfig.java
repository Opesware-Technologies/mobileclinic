package com.opeshealth.revenue_cycle.infrastructure.payments;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.SecretResolver;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.provider.ProviderHttp;
import com.opeshealth.platform.application.WebhookSignatures;
import com.opeshealth.revenue_cycle.application.BillingService;
import com.opeshealth.revenue_cycle.application.RevenueRepository;
import com.opeshealth.revenue_cycle.application.payments.CollectionService;
import com.opeshealth.revenue_cycle.application.payments.PaymentProvider;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Wires the payment provider adapters. Nothing is active by default: each adapter exists only when its {@code opes.payments.<provider>.enabled=true} and all of its (non-secret)
 * settings are set; every credential is a secret REFERENCE (environment variable name), never a value. With no adapter the collection service refuses requests (fail closed).
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PaymentProvidersConfig {
    @Bean @ConditionalOnMissingBean SecretResolver secretResolver() { return SecretResolver.environment(); }

    @Bean @ConditionalOnMissingBean ProviderHttp providerHttp() { return ProviderHttp.defaults(); }

    @Bean
    @ConditionalOnProperty(name = "opes.payments.mtn.enabled", havingValue = "true")
    MtnMomoCollectionProvider mtnMomoProvider(SecretResolver secrets, ProviderHttp http, @Value("${opes.payments.mtn.base-url}") String baseUrl, @Value("${opes.payments.mtn.target-environment}") String env,
            @Value("${opes.payments.mtn.subscription-key-ref}") String sub, @Value("${opes.payments.mtn.api-user-ref}") String user, @Value("${opes.payments.mtn.api-key-ref}") String key) {
        return new MtnMomoCollectionProvider(new MtnMomoCollectionProvider.Config(baseUrl, env, sub, user, key), secrets, http);
    }

    @Bean
    @ConditionalOnProperty(name = "opes.payments.orange.enabled", havingValue = "true")
    OrangeMoneyWebPaymentProvider orangeMoneyProvider(SecretResolver secrets, ProviderHttp http, @Value("${opes.payments.orange.base-url}") String baseUrl, @Value("${opes.payments.orange.oauth-url}") String oauth,
            @Value("${opes.payments.orange.country}") String country, @Value("${opes.payments.orange.authorization-header-ref}") String auth, @Value("${opes.payments.orange.merchant-key-ref}") String merchant,
            @Value("${opes.payments.orange.return-url}") String ret, @Value("${opes.payments.orange.cancel-url}") String cancel, @Value("${opes.payments.orange.lang:fr}") String lang) {
        return new OrangeMoneyWebPaymentProvider(new OrangeMoneyWebPaymentProvider.Config(baseUrl, oauth, country, auth, merchant, ret, cancel, lang), secrets, http);
    }

    @Bean
    CollectionService collectionService(TenantScopedTransactions tx, JdbcTemplate jdbc, RevenueRepository repo, BillingService billing, List<PaymentProvider> providers, IdempotencyKeys idem, Clock clock, SecretResolver secrets,
            com.opeshealth.platform.application.AuditRecorder audit, @Value("${opes.payments.currency:XAF}") String currency, @Value("${opes.payments.callback-base-url:}") String callbackBase,
            @Value("${opes.payments.webhook-secret-ref:OPES_PAYMENTS_WEBHOOK_SECRET}") String secretRef,
            @Value("${opes.payments.portal.per-account-per-day:10}") int perAccount, @Value("${opes.payments.portal.per-phone-per-day:5}") int perPhone,
            @Value("${opes.payments.portal.burst-per-minute:3}") int burst) {
        Map<String, PaymentProvider> byName = new LinkedHashMap<>();
        for (PaymentProvider p : providers) byName.put(p.name(), p);
        return new CollectionService(tx, jdbc, repo, billing, byName, idem, clock, currency, (tenantId, collectionId) -> {
            return callbackBase + "/api/v1/provider-callbacks/payments/" + tenantId + "/" + collectionId + "?sig=" + WebhookSignatures.urlToken(secrets.resolve(secretRef), "pay:" + tenantId + ":" + collectionId);
        }).withAudit(audit).withPortalQuotas(new CollectionService.PortalQuotas(perAccount, perPhone))
                .withPortalBurstLimiter(new com.opeshealth.platform.application.ratelimit.RateLimiter("mobile_money_burst", com.opeshealth.platform.application.ratelimit.RateLimiter.Config.of(Math.max(1, burst), 60), clock));
    }
}
