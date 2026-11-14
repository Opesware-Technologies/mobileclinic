package com.opeshealth.platform.infrastructure.security.identity;

import com.opeshealth.platform.application.RoleCatalogueService;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.identity.BackendTokens;
import com.opeshealth.platform.application.identity.IdentityPolicy;
import com.opeshealth.platform.application.identity.JwksFetcher;
import com.opeshealth.platform.application.identity.LoginRoleService;
import com.opeshealth.platform.application.identity.MembershipClaimMapper;
import com.opeshealth.platform.application.identity.TokenExchangeService;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdentityRepository;
import com.opeshealth.platform.infrastructure.security.SecurityProperties;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** Beans of the membership-enforced identity bridge. The directory and the login-role service always exist (kernel); the rest only when configured. */
@Configuration
@EnableConfigurationProperties({IdentityProperties.class, SecurityProperties.class})
public class IdentityBridgeConfig {
    @Bean
    JdbcIdentityRepository identityRepository(JdbcTemplate jdbc, PlatformTransactionManager tm) { return new JdbcIdentityRepository(jdbc, tm); }

    @Bean
    IdentityPolicy identityPolicy(IdentityProperties p, SecurityProperties security) {
        IdentityBridgeFactory.validate(p, security.firebase());
        return IdentityBridgeFactory.policy(p);
    }

    @Bean
    LoginRoleService loginRoleService(TenantScopedTransactions tx, JdbcIdentityRepository repo, RoleCatalogueService catalogue, IdentityPolicy policy, ObjectProvider<Clock> clock) {
        // the catalogue service IS the PermissionChecker (two beans of that type exist)
        return new LoginRoleService(tx, repo, catalogue, policy, clock.getIfAvailable(Clock::systemUTC));
    }

    /** The only network-facing piece of the membership bridge; a test or another deployment may replace it. */
    @Bean
    @ConditionalOnMissingBean(JwksFetcher.class)
    @ConditionalOnProperty(name = "opes.security.mode", havingValue = "firebase")
    JwksFetcher firebaseJwksFetcher() { return new HttpJwksFetcher(); }

    @Bean
    @ConditionalOnProperty(name = "opes.security.identity.exchange.enabled", havingValue = "true")
    BackendTokens backendTokens(IdentityProperties p, ObjectProvider<Clock> clock) { return IdentityBridgeFactory.backendTokens(p, clock.getIfAvailable(Clock::systemUTC)); }

    @Bean
    @ConditionalOnProperty(name = "opes.security.identity.exchange.enabled", havingValue = "true")
    TokenExchangeService tokenExchangeService(IdentityProperties p, SecurityProperties security, JwksFetcher fetcher, JdbcIdentityRepository directory, IdentityPolicy policy,
            BackendTokens tokens, ObjectProvider<Clock> clock) {
        return new TokenExchangeService(IdentityBridgeFactory.firebaseVerifier(security.firebaseProjectId(), security.firebaseJwksUri(), p, fetcher, clock.getIfAvailable(Clock::systemUTC)),
                new MembershipClaimMapper(directory, policy), tokens);
    }
}
