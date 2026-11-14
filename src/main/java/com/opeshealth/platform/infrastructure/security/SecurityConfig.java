package com.opeshealth.platform.infrastructure.security;

import com.opeshealth.platform.application.StepUpMfaService;
import com.opeshealth.platform.application.identity.BackendTokens;
import com.opeshealth.platform.application.identity.IdentityBridge;
import com.opeshealth.platform.application.identity.IdentityDirectory;
import com.opeshealth.platform.application.identity.IdentityPolicy;
import com.opeshealth.platform.application.identity.JwksFetcher;
import com.opeshealth.platform.application.identity.MembershipClaimMapper;
import com.opeshealth.platform.infrastructure.security.identity.BrokeredJwtMapper;
import com.opeshealth.platform.infrastructure.security.identity.IdentityBridgeAuthenticationFilter;
import com.opeshealth.platform.infrastructure.security.identity.IdentityBridgeFactory;
import com.opeshealth.platform.infrastructure.security.identity.IdentityProperties;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityProperties props, Environment env,
            ObjectProvider<com.opeshealth.platform.application.ApiKeyGateway> apiKeys, ObjectProvider<IdentityProperties> identityProps,
            ObjectProvider<IdentityPolicy> identityPolicy, ObjectProvider<IdentityDirectory> directory, ObjectProvider<JwksFetcher> jwksFetcher,
            ObjectProvider<BackendTokens> backendTokens, ObjectProvider<Clock> clock) throws Exception {
        // Refuses header auth outside demo/test AND permit-all under a production-like profile (threat T32).
        ProductionSecurityGuard.check(props, env.getActiveProfiles());
        http.csrf(AbstractHttpConfigurer::disable);
        if (!props.keycloak()) {
            // Legacy/demo mode until per-tenant cut-over: behaviour unchanged.
            return http.authorizeHttpRequests(a -> a.anyRequest().permitAll()).build();
        }
        IdentityProperties identity = identityProps.getIfAvailable(IdentityProperties::defaults);
        IdentityBridgeFactory.validate(identity); // unknown provider / claim-source: refuse to start, never fall back
        IdentityPolicy policy = identityPolicy.getIfAvailable(() -> IdentityBridgeFactory.policy(identity));
        com.opeshealth.platform.application.ApiKeyGateway gateway = apiKeys.getIfAvailable();

        if (!identity.provider().equals(IdentityProperties.KEYCLOAK)) {
            // Options A (firebase) and B (exchange): the bearer is judged by the identity bridge; tenant, facilities and roles come from the membership table.
            Clock c = clock.getIfAvailable(Clock::systemUTC);
            IdentityDirectory dir = directory.getIfAvailable();
            if (dir == null) throw new IllegalStateException("identity provider '" + identity.provider() + "' needs the membership store (a JDBC datasource)");
            boolean exchange = identity.provider().equals(IdentityProperties.EXCHANGE);
            IdentityBridge bridge;
            if (exchange) {
                BackendTokens tokens = backendTokens.getIfAvailable();
                if (tokens == null) throw new IllegalStateException("identity provider 'exchange' needs opes.security.identity.exchange.signing-secret");
                IdentityBridgeFactory.firebaseVerifier(identity, jwksFetcher.getIfAvailable(), c); // validates the upstream settings at startup
                bridge = IdentityBridgeFactory.exchange(tokens, dir, policy);
            } else {
                bridge = IdentityBridgeFactory.firebase(IdentityBridgeFactory.firebaseVerifier(identity, jwksFetcher.getIfAvailable(), c), dir, policy);
            }
            http
                    .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                    .authorizeHttpRequests(a -> {
                        a.requestMatchers("/actuator/health/**").permitAll();
                        // Option B: the exchange route authenticates by the upstream token in its body.
                        if (exchange) a.requestMatchers(HttpMethod.POST, com.opeshealth.platform.api.TokenExchangeController.PATH).permitAll();
                        a.anyRequest().authenticated();
                    })
                    .exceptionHandling(e -> e
                            .authenticationEntryPoint((req, res, ex) -> IdentityBridgeAuthenticationFilter.writeUnauthenticated(res))
                            .accessDeniedHandler((req, res, ex) -> IdentityBridgeAuthenticationFilter.writeForbidden(res)))
                    .addFilterBefore(new IdentityBridgeAuthenticationFilter(bridge), BearerTokenAuthenticationFilter.class);
            if (gateway != null) http.addFilterBefore(new ApiKeyAuthenticationFilter(gateway), IdentityBridgeAuthenticationFilter.class);
            return http.build();
        }

        // Provider keycloak (default; also option C when Keycloak brokers the sign-in): the resource-server chain as before.
        // claim-source token (default): tenant from the signed tenant_id claim. claim-source membership: the server-side table decides.
        java.util.function.Function<org.springframework.security.oauth2.jwt.Jwt, com.opeshealth.platform.domain.TenantContext> mapper;
        if (identity.membershipClaims()) {
            IdentityDirectory dir = directory.getIfAvailable();
            if (dir == null) throw new IllegalStateException("claim-source 'membership' needs the membership store (a JDBC datasource)");
            mapper = new BrokeredJwtMapper(new MembershipClaimMapper(dir, policy))::toContext;
        } else {
            // Unchanged converter (D200). Optional hardening only: with a configured platform tenant, platform_admin is stripped from any other tenant's token.
            String platformTenant = policy.platformAdminTenantId();
            mapper = platformTenant == null ? KeycloakJwtConverter::toContext : jwt -> restrictPlatformAdmin(KeycloakJwtConverter.toContext(jwt), platformTenant);
        }
        JwtAuthenticationConverter conv = new JwtAuthenticationConverter();
        conv.setJwtGrantedAuthoritiesConverter(KeycloakJwtConverter::authorities);
        http
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(conv)))
                .addFilterAfter(new TenantContextFilter(mapper), BearerTokenAuthenticationFilter.class);
        // API keys (flag opes.api-keys.enabled, default OFF): an extra, independent path that only handles "Authorization: ApiKey ...".
        // The bearer/JWT chain above is unchanged and runs for everything else.
        if (gateway != null) http.addFilterBefore(new ApiKeyAuthenticationFilter(gateway), BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    static com.opeshealth.platform.domain.TenantContext restrictPlatformAdmin(com.opeshealth.platform.domain.TenantContext ctx, String platformTenant) {
        if (!ctx.hasRole(IdentityPolicy.PLATFORM_ADMIN) || platformTenant.equals(ctx.tenantId())) return ctx;
        java.util.Set<String> roles = new java.util.LinkedHashSet<>(ctx.roles());
        roles.remove(IdentityPolicy.PLATFORM_ADMIN);
        return new com.opeshealth.platform.domain.TenantContext(ctx.tenantId(), ctx.allowedFacilityIds(), ctx.actorId(), roles, ctx.mfaVerified());
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.security.step-up-secret")
    StepUpMfaService stepUpMfaService(SecurityProperties p) {
        return new StepUpMfaService(p.stepUpSecret(), Clock.systemUTC(), Duration.ofMinutes(15));
    }
}
