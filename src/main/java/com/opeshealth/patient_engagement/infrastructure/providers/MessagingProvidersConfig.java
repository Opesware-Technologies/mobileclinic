package com.opeshealth.patient_engagement.infrastructure.providers;

import com.opeshealth.patient_engagement.application.DeliveryReceiptService;
import com.opeshealth.patient_engagement.application.NotificationProvider;
import com.opeshealth.patient_engagement.application.ApprovedTemplateProvider;
import com.opeshealth.patient_engagement.application.OptOutHonouringProvider;
import com.opeshealth.patient_engagement.infrastructure.JdbcDeliveryReceiptRepository;
import com.opeshealth.platform.application.SecretResolver;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.infrastructure.provider.ProviderHttp;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Messaging adapters, each OFF unless {@code opes.messaging.<channel>.enabled=true} with its settings; credentials are secret references (environment variable names). Every adapter is wrapped in
 * the send-time opt-out check and the clinic-approved template allow-list ({@code opes.messaging.approved-templates}, comma separated, default empty = nothing leaves). With none enabled the delivery engine leaves dispatches queued (fail closed, D441).
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MessagingProvidersConfig {
    @Bean @ConditionalOnMissingBean SecretResolver secretResolver() { return SecretResolver.environment(); }
    @Bean @ConditionalOnMissingBean ProviderHttp providerHttp() { return ProviderHttp.defaults(); }
    @Bean JdbcDeliveryReceiptRepository deliveryReceiptRepository(JdbcTemplate jdbc) { return new JdbcDeliveryReceiptRepository(jdbc); }

    @Bean
    DeliveryReceiptService deliveryReceiptService(TenantScopedTransactions tx, JdbcDeliveryReceiptRepository repo, Clock clock) { return new DeliveryReceiptService(tx, repo, clock); }

    @Bean
    @ConditionalOnProperty(name = "opes.messaging.sms.enabled", havingValue = "true")
    NotificationProvider smsProvider(SecretResolver secrets, ProviderHttp http, JdbcDeliveryReceiptRepository repo, @Value("${opes.messaging.approved-templates:}") String approved, @Value("${opes.messaging.sms.base-url}") String baseUrl,
            @Value("${opes.messaging.sms.username-ref}") String user, @Value("${opes.messaging.sms.api-key-ref}") String key, @Value("${opes.messaging.sms.sender-id:}") String sender) {
        return new ApprovedTemplateProvider(new OptOutHonouringProvider(new AfricasTalkingSmsProvider(new AfricasTalkingSmsProvider.Config(baseUrl, user, key, sender), secrets, http), repo.optOutLookup()), templates(approved));
    }

    @Bean
    @ConditionalOnProperty(name = "opes.messaging.whatsapp.enabled", havingValue = "true")
    NotificationProvider whatsappProvider(SecretResolver secrets, ProviderHttp http, JdbcDeliveryReceiptRepository repo, @Value("${opes.messaging.approved-templates:}") String approved, @Value("${opes.messaging.whatsapp.graph-base-url:https://graph.facebook.com}") String base,
            @Value("${opes.messaging.whatsapp.api-version}") String version, @Value("${opes.messaging.whatsapp.phone-number-id-ref}") String pid, @Value("${opes.messaging.whatsapp.access-token-ref}") String token) {
        return new ApprovedTemplateProvider(new OptOutHonouringProvider(new WhatsAppCloudProvider(new WhatsAppCloudProvider.Config(base, version, pid, token), secrets, http), repo.optOutLookup()), templates(approved));
    }

    /** Comma-separated clinic-approved template codes; blank = none. */
    static java.util.Set<String> templates(String csv) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (String t : csv == null ? new String[0] : csv.split(",")) if (!t.isBlank()) out.add(t.trim());
        return out;
    }
}
