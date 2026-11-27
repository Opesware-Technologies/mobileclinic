package com.opeshealth.platform.infrastructure.security;

import com.opeshealth.platform.application.StepUpMfaService;
import com.opeshealth.platform.application.identity.BackendTokens;
import com.opeshealth.platform.application.identity.IdentityBridge;
import com.opeshealth.platform.application.identity.IdentityDirectory;
import com.opeshealth.platform.application.identity.IdentityPolicy;
import com.opeshealth.platform.application.identity.JwksFetcher;
import com.opeshealth.platform.application.identity.MembershipClaimMapper;
import com.opeshealth.platform.infrastructure.security.identity.BrokeredJwtMapper;
import com.opeshealth.platform.infrastructure.security.identity.FirebaseTokenVerifier;
import com.opeshealth.platform.infrastructure.security.identity.IdentityBridgeAuthenticationFilter;
import com.opeshealth.platform.infrastructure.security.identity.IdentityBridgeFactory;
import com.opeshealth.platform.infrastructure.security.identity.IdentityProperties;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfig {
    static final String PROVIDER_CALLBACKS = "/api/v1/provider-callbacks/**";
    /** Public verification of a printed document code (GET only; answers no patient data, rate limited in the controller). */
    static final String PUBLIC_DOCUMENT_VERIFY = "/api/v1/public/documents/verify/*";
    static final String PUBLIC_MOBILE_APP_CONFIG = com.opeshealth.platform.api.MobileAppConfigController.PATH;
    /** Native in-app sign-in (POST only, exact paths; the signed-in routes under the same base are NOT public). Keycloak mode only; the routes exist only with opes.native-auth.enabled. */
    static final String[] PUBLIC_NATIVE_AUTH = com.opeshealth.platform.api.NativeAuthController.PUBLIC_PATHS;
    /** Public verification of a staff achievement share card (GET only; snapshot counts and labels, no patient data, rate limited in the controller). */
    static final String PUBLIC_ACHIEVEMENT_VERIFY = "/api/v1/public/achievements/verify/*";
    /** Public reader feedback of the static articles (https://medicabria.com/news/<slug>): GET the summary + approved comments; POST a rating or a comment only.
     *  Platform-global data, no PHI; validated, honeypot, rate limited and moderated in PublicArticleFeedbackController / ArticleFeedbackService. */
    static final String PUBLIC_ARTICLE_FEEDBACK = "/api/v1/public/articles/*/feedback";
    static final String[] PUBLIC_ARTICLE_FEEDBACK_WRITES = {"/api/v1/public/articles/*/ratings", "/api/v1/public/articles/*/comments"};
    /** Public website forms (contact / proposals / scoping, facility sign-up request): POST only, exact paths; stored as NEW for operators, validated,
     *  honeypot, rate limited; never creates a tenant or an account (PublicWebsiteIntakeController / WebsiteIntakeService). */
    static final String[] PUBLIC_WEBSITE_INTAKE = {"/api/v1/public/contact-inquiries", "/api/v1/public/signup-requests"};


    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityProperties props, org.springframework.core.env.Environment env,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.ApiKeyGateway> apiKeys,
            org.springframework.beans.factory.ObjectProvider<IdentityProperties> identityProps,
            org.springframework.beans.factory.ObjectProvider<IdentityPolicy> identityPolicy,
            org.springframework.beans.factory.ObjectProvider<IdentityDirectory> directory,
            org.springframework.beans.factory.ObjectProvider<JwksFetcher> jwksFetcher,
            org.springframework.beans.factory.ObjectProvider<BackendTokens> backendTokens,
            org.springframework.beans.factory.ObjectProvider<Clock> clock,
            org.springframework.beans.factory.ObjectProvider<com.opeshealth.platform.application.OpesMetrics> metrics) throws Exception {
        // Refuses header auth outside demo/test AND permit-all under a production-like profile (threat M32).
        ProductionSecurityGuard.check(props, env.getActiveProfiles());
        if (props.keycloak() && java.util.Arrays.stream(env.getActiveProfiles()).anyMatch(ProductionSecurityGuard.STRICT_PROFILES::contains)
                && !isBlank(env.getProperty("spring.security.oauth2.resourceserver.jwt.issuer-uri")) && isBlank(env.getProperty("opes.security.keycloak-audience")))
            throw new IllegalStateException("keycloak mode with a realm issuer-uri requires opes.security.keycloak-audience (OPES_KEYCLOAK_AUDIENCE): a token for another client of the realm must not be accepted (D1510)");
        http.csrf(AbstractHttpConfigurer::disable);
        if (!props.jwt()) {
            // Legacy/demo mode until per-tenant cut-over: behaviour unchanged.
            return http.authorizeHttpRequests(a -> a.anyRequest().permitAll()).build();
        }
        IdentityProperties identity = identityProps.getIfAvailable(IdentityProperties::defaults);
        IdentityBridgeFactory.validate(identity, props.firebase()); // a typo refuses to start, it never falls back
        IdentityPolicy policy = identityPolicy.getIfAvailable(() -> IdentityBridgeFactory.policy(identity));
        com.opeshealth.platform.application.ApiKeyGateway gateway = apiKeys.getIfAvailable();

        if (props.firebase() && (identity.membershipClaims() || identity.exchangeEnabled())) {
            // Membership-enforced bridge (D237-D245): the bearer is verified here (option A: the Firebase ID token; option B: the backend token of
            // the exchange) and tenant, facilities and roles are read from platform.user_memberships on EVERY request. No custom claim is needed.
            Clock c = clock.getIfAvailable(Clock::systemUTC);
            IdentityDirectory dir = directory.getIfAvailable();
            if (dir == null) throw new IllegalStateException("the membership-enforced identity bridge needs the membership store (a JDBC datasource)");
            boolean exchange = identity.exchangeEnabled();
            FirebaseTokenVerifier upstream = IdentityBridgeFactory.firebaseVerifier(props.firebaseProjectId(), props.firebaseJwksUri(), identity, jwksFetcher.getIfAvailable(), c);
            IdentityBridge bridge;
            if (exchange) {
                BackendTokens tokens = backendTokens.getIfAvailable();
                if (tokens == null) throw new IllegalStateException("opes.security.identity.exchange.enabled needs opes.security.identity.exchange.signing-secret");
                bridge = IdentityBridgeFactory.exchange(tokens, dir, policy);
            } else {
                bridge = IdentityBridgeFactory.firebaseMembership(upstream, dir, policy);
            }
            http
                    .sessionManagement(s -> s.sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
                    .authorizeHttpRequests(a -> {
                        a.requestMatchers("/actuator/health/**").permitAll();
                        a.requestMatchers(PROVIDER_CALLBACKS).permitAll();   // provider webhooks authenticate by signature/token in the receiver, never by a user token
                        a.requestMatchers(org.springframework.http.HttpMethod.GET, PUBLIC_DOCUMENT_VERIFY).permitAll();   // QR verification of printed documents, no PHI
                        a.requestMatchers(org.springframework.http.HttpMethod.GET, PUBLIC_MOBILE_APP_CONFIG).permitAll();   // mobile min/latest version + maintenance notice, configuration only, no PHI
                        a.requestMatchers(org.springframework.http.HttpMethod.GET, PUBLIC_ACHIEVEMENT_VERIFY).permitAll();   // QR verification of staff achievement cards, snapshot counts only, no PHI
                        a.requestMatchers(org.springframework.http.HttpMethod.GET, PUBLIC_ARTICLE_FEEDBACK).permitAll();   // article ratings summary + approved comments, platform-global, no PHI
                        a.requestMatchers(org.springframework.http.HttpMethod.POST, PUBLIC_ARTICLE_FEEDBACK_WRITES).permitAll();   // article rating / comment (pending moderation), validated + rate limited
                        a.requestMatchers(org.springframework.http.HttpMethod.POST, PUBLIC_WEBSITE_INTAKE).permitAll();   // website contact / sign-up forms, stored for operators, validated + rate limited
                        // Option B: the exchange route authenticates by the upstream token in its body.
                        if (exchange) a.requestMatchers(org.springframework.http.HttpMethod.POST, com.opeshealth.platform.api.TokenExchangeController.PATH).permitAll();
                        a.anyRequest().authenticated();
                    })
                    .exceptionHandling(e -> e
                            .authenticationEntryPoint((req, res, ex) -> IdentityBridgeAuthenticationFilter.writeUnauthenticated(res))
                            .accessDeniedHandler((req, res, ex) -> IdentityBridgeAuthenticationFilter.writeForbidden(res)))
                    .addFilterBefore(new IdentityBridgeAuthenticationFilter(bridge), BearerTokenAuthenticationFilter.class);
            if (gateway != null) http.addFilterBefore(new ApiKeyAuthenticationFilter(gateway), IdentityBridgeAuthenticationFilter.class);
            return http.build();
        }

        // Resource-server chain as before (D230/D231 for firebase, Keycloak otherwise). Only the claim mapping is pluggable for Keycloak:
        // claim-source membership (option C hardened) lets the server-side membership decide; the token's tenant_id must then agree with it.
        java.util.function.Function<org.springframework.security.oauth2.jwt.Jwt, com.opeshealth.platform.domain.TenantContext> mapper;
        if (props.firebase()) {
            mapper = FirebaseJwtConverter::toContext;
        } else if (identity.membershipClaims()) {
            IdentityDirectory dir = directory.getIfAvailable();
            if (dir == null) throw new IllegalStateException("claim-source 'membership' needs the membership store (a JDBC datasource)");
            BrokeredJwtMapper brokered = new BrokeredJwtMapper(new MembershipClaimMapper(dir, policy));
            mapper = jwt -> {
                try {
                    return brokered.toContext(jwt);
                } catch (com.opeshealth.platform.application.identity.IdentityException e) {
                    throw new IllegalArgumentException("no tenant scope", e); // TenantContextFilter answers 403 (fail closed)
                }
            };
        } else {
            // Unchanged converter (D200). Optional hardening only: with a configured platform tenant, platform_admin is stripped from any other tenant's token.
            String platformTenant = policy.platformAdminTenantId();
            mapper = platformTenant == null ? KeycloakJwtConverter::toContext : jwt -> restrictPlatformAdmin(KeycloakJwtConverter.toContext(jwt), platformTenant);
        }
        JwtAuthenticationConverter conv = new JwtAuthenticationConverter();
        conv.setJwtGrantedAuthoritiesConverter(props.firebase() ? FirebaseJwtConverter::authorities : KeycloakJwtConverter::authorities);
        http
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**").permitAll()
                        .requestMatchers(PROVIDER_CALLBACKS).permitAll()   // provider webhooks authenticate by signature/token in the receiver, never by a user token
                        .requestMatchers(org.springframework.http.HttpMethod.GET, PUBLIC_DOCUMENT_VERIFY).permitAll()   // QR verification of printed documents, no PHI
                        .requestMatchers(org.springframework.http.HttpMethod.GET, PUBLIC_MOBILE_APP_CONFIG).permitAll()   // mobile min/latest version + maintenance notice, configuration only, no PHI
                        .requestMatchers(org.springframework.http.HttpMethod.POST, PUBLIC_NATIVE_AUTH).permitAll()   // native in-app sign-in broker: each route authenticates by what it carries, rate limited
                        .requestMatchers(org.springframework.http.HttpMethod.GET, PUBLIC_ACHIEVEMENT_VERIFY).permitAll()   // QR verification of staff achievement cards, snapshot counts only, no PHI
                        .requestMatchers(org.springframework.http.HttpMethod.GET, PUBLIC_ARTICLE_FEEDBACK).permitAll()   // article ratings summary + approved comments, platform-global, no PHI
                        .requestMatchers(org.springframework.http.HttpMethod.POST, PUBLIC_ARTICLE_FEEDBACK_WRITES).permitAll()   // article rating / comment (pending moderation), validated + rate limited
                        .requestMatchers(org.springframework.http.HttpMethod.POST, PUBLIC_WEBSITE_INTAKE).permitAll()   // website contact / sign-up forms, stored for operators, validated + rate limited
                        .anyRequest().authenticated())
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(conv)))
                .addFilterAfter(new TenantContextFilter(mapper), BearerTokenAuthenticationFilter.class);
        // API keys (flag opes.api-keys.enabled, default OFF): an extra, independent path that only handles "Authorization: ApiKey ...".
        // The bearer/JWT chain above is unchanged and runs for everything else.
        if (gateway != null) http.addFilterBefore(new ApiKeyAuthenticationFilter(gateway, metrics.getIfAvailable(() -> com.opeshealth.platform.application.OpesMetrics.NOOP)), BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }

    static com.opeshealth.platform.domain.TenantContext restrictPlatformAdmin(com.opeshealth.platform.domain.TenantContext ctx, String platformTenant) {
        if (!ctx.hasRole(IdentityPolicy.PLATFORM_ADMIN) || platformTenant.equals(ctx.tenantId())) return ctx;
        java.util.Set<String> roles = new java.util.LinkedHashSet<>(ctx.roles());
        roles.remove(IdentityPolicy.PLATFORM_ADMIN);
        return new com.opeshealth.platform.domain.TenantContext(ctx.tenantId(), ctx.allowedFacilityIds(), ctx.actorId(), roles, ctx.mfaVerified());
    }

    /** Firebase mode only (D230): the decoder that verifies Firebase ID tokens; keycloak mode keeps Spring's property-configured decoder. */
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.security.mode", havingValue = "firebase")
    org.springframework.security.oauth2.jwt.JwtDecoder firebaseJwtDecoder(SecurityProperties p) {
        return FirebaseTokens.decoder(p.firebaseProjectId(), p.firebaseJwksUri(), Clock.systemUTC());
    }

    /** Keycloak mode (D1510): signature + issuer + AUDIENCE + expiry. Active when opes.security.keycloak-audience is set (the prod profile requires it). */
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnExpression("'${opes.security.mode:disabled}' == 'keycloak' and !'${opes.security.keycloak-audience:}'.isEmpty()")
    org.springframework.security.oauth2.jwt.JwtDecoder keycloakJwtDecoder(org.springframework.core.env.Environment env) {
        return KeycloakTokens.decoder(env.getProperty("spring.security.oauth2.resourceserver.jwt.issuer-uri"), env.getProperty("opes.security.keycloak-audience"), Clock.systemUTC());
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.security.step-up-secret")
    StepUpMfaService stepUpMfaService(SecurityProperties p) {
        return new StepUpMfaService(p.stepUpSecret(), Clock.systemUTC(), Duration.ofMinutes(15));
    }
}
