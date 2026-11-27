package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.application.IdentityEventImport;
import com.opeshealth.governance.application.IdentityEventSource;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Keycloak sign-in event import into the audit chain. Default OFF: exists only with opes.api.v1.enabled, opes.jobs.enabled AND
 * opes.audit.keycloak-import.enabled=true. Secret from the environment only (OPES_AUDIT_KEYCLOAK_SECRET). See docs/deploy/keycloak-changes/feat-audit-trail.md.
 */
@Configuration
@ConditionalOnExpression("'${opes.api.v1.enabled:false}' == 'true' and '${opes.jobs.enabled:false}' == 'true' and '${opes.audit.keycloak-import.enabled:false}' == 'true'")
public class IdentityEventImportConfig {
    @Bean
    @ConditionalOnMissingBean(IdentityEventSource.class)
    IdentityEventSource keycloakIdentityEventSource(Clock clock, @Value("${opes.audit.keycloak-import.base-url:}") String baseUrl, @Value("${opes.audit.keycloak-import.realm:opes}") String realm,
            @Value("${opes.audit.keycloak-import.client-id:opes-audit-events}") String clientId, @Value("${OPES_AUDIT_KEYCLOAK_SECRET:}") String secret,
            @Value("${opes.audit.keycloak-import.timeout-seconds:10}") long timeout) {
        var settings = new KeycloakIdentityEventSource.Settings(baseUrl, realm, clientId, secret, Duration.ofSeconds(timeout));
        return new KeycloakIdentityEventSource(settings, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(timeout)).build(), clock);
    }

    @Bean
    IdentityEventImport identityEventImport(TenantScopedTransactions tx, JdbcTemplate jdbc, AuditService audit, IdentityEventSource source, Clock clock,
            @Value("${opes.audit.keycloak-import.first-lookback-hours:24}") long lookback, @Value("${opes.audit.keycloak-import.batch:500}") int batch) {
        return new IdentityEventImport(tx, jdbc, audit, source, clock, Duration.ofHours(lookback), batch);
    }
}
