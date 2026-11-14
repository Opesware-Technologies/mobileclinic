package com.opeshealth.platform.infrastructure.security.identity;

import com.opeshealth.platform.application.RoleCatalogueService;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.identity.BackendTokens;
import com.opeshealth.platform.application.identity.IdentityAdminService;
import com.opeshealth.platform.application.identity.IdentityPolicy;
import com.opeshealth.platform.application.identity.JwksFetcher;
import com.opeshealth.platform.application.identity.MembershipClaimMapper;
import com.opeshealth.platform.application.identity.TokenExchangeService;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdentityRepository;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** Beans of the identity bridge. The membership store and its admin service always exist (kernel); provider-specific beans only for their provider. */
@Configuration
@EnableConfigurationProperties(IdentityProperties.class)
public class IdentityBridgeConfig {
    @Bean
    JdbcIdentityRepository identityRepository(JdbcTemplate jdbc, PlatformTransactionManager tm) { return new JdbcIdentityRepository(jdbc, tm); }

    @Bean
    IdentityPolicy identityPolicy(IdentityProperties p) {
        IdentityBridgeFactory.validate(p);
        return IdentityBridgeFactory.policy(p);
    }

    @Bean
    IdentityAdminService identityAdminService(TenantScopedTransactions tx, JdbcIdentityRepository repo, RoleCatalogueService catalogue,
            IdentityPolicy policy, IdentityProperties p, @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:}") String keycloakIssuer, ObjectProvider<Clock> clock) {
        return new IdentityAdminService(tx, repo, catalogue, catalogue, policy, // the catalogue service IS the PermissionChecker (two beans of that type exist)
                 IdentityBridgeFactory.membershipIssuer(p, keycloakIssuer), clock.getIfAvailable(Clock::systemUTC));
    }

    /** The only network-facing piece; a test or another deployment may replace it. Created for the providers that verify Firebase tokens. */
    @Bean
    @ConditionalOnMissingBean(JwksFetcher.class)
    @ConditionalOnProperty(name = "opes.security.identity.provider", havingValue = "firebase")
    JwksFetcher firebaseJwksFetcher() { return new HttpJwksFetcher(); }

    @Bean
    @ConditionalOnMissingBean(JwksFetcher.class)
    @ConditionalOnProperty(name = "opes.security.identity.provider", havingValue = "exchange")
    JwksFetcher exchangeJwksFetcher() { return new HttpJwksFetcher(); }

    @Bean
    @ConditionalOnProperty(name = "opes.security.identity.provider", havingValue = "exchange")
    BackendTokens backendTokens(IdentityProperties p, ObjectProvider<Clock> clock) { return IdentityBridgeFactory.backendTokens(p, clock.getIfAvailable(Clock::systemUTC)); }

    @Bean
    @ConditionalOnProperty(name = "opes.security.identity.provider", havingValue = "exchange")
    TokenExchangeService tokenExchangeService(IdentityProperties p, JwksFetcher fetcher, JdbcIdentityRepository directory, IdentityPolicy policy, BackendTokens tokens, ObjectProvider<Clock> clock) {
        return new TokenExchangeService(IdentityBridgeFactory.firebaseVerifier(p, fetcher, clock.getIfAvailable(Clock::systemUTC)), new MembershipClaimMapper(directory, policy), tokens);
    }
}
