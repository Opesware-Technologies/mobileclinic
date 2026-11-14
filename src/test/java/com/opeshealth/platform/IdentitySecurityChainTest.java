package com.opeshealth.platform;

import static com.opeshealth.platform.SyntheticIdentity.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.api.TokenExchangeController;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.identity.IdentityDirectory;
import com.opeshealth.platform.application.identity.JwksFetcher;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.security.SecurityConfig;
import com.opeshealth.platform.infrastructure.security.identity.IdentityProperties;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/**
 * The REAL Spring Security filter chain built by SecurityConfig, per configuration (docs/IDENTITY_THREAT_MODEL.md M14, M16, M32, M33):
 * nothing is reachable without a verified bearer in strict mode, client-supplied tenant hints are ignored, permit-all and unknown
 * providers refuse to start under a production profile, and the default Keycloak path still answers 401. Synthetic keys, fake JWKS
 * fetcher, in-memory membership: no database, no network.
 */
class IdentitySecurityChainTest {
    private static Key google;
    private static final MutableClock CLOCK = new MutableClock(T0);
    private static final Map<String, IdentityDirectory.Membership> MEMBERS = new ConcurrentHashMap<>();
    private final List<AnnotationConfigWebApplicationContext> open = new java.util.ArrayList<>();

    @BeforeAll
    static void keys() { google = newKey("kid-google-1"); }

    @AfterEach
    void close() {
        open.forEach(AnnotationConfigWebApplicationContext::close);
        MEMBERS.clear();
        assertThat(TenantContextHolder.get()).isEmpty();
    }

    @RestController
    static class Probe {
        @GetMapping("/api/v1/probe")
        Map<String, Object> probe() {
            // an unauthenticated request has no tenant context at all
            Optional<TenantContext> ctx = TenantContextHolder.get();
            Map<String, Object> out = new HashMap<>();
            out.put("tenant", ctx.map(TenantContext::tenantId).orElse(null));
            out.put("actor", ctx.map(TenantContext::actorId).orElse(null));
            out.put("roles", ctx.map(c -> List.copyOf(new java.util.TreeSet<>(c.roles()))).orElse(List.of()));
            out.put("facilities", ctx.map(c -> List.copyOf(new java.util.TreeSet<>(c.allowedFacilityIds()))).orElse(List.of()));
            return out;
        }

        @PostMapping(TokenExchangeController.PATH)
        Map<String, Object> exchangeStandIn() { return Map.of("reached", true); }
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @EnableConfigurationProperties(IdentityProperties.class)
    @Import({SecurityConfig.class, Probe.class})
    static class App {
        @Bean Clock clock() { return CLOCK; }

        @Bean JwksFetcher jwksFetcher() { return new FakeFetcher(jwks(google)); }

        @Bean IdentityDirectory identityDirectory() { return subject -> Optional.ofNullable(MEMBERS.get(subject)); }

        @Bean
        @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty("test.exchange-secret")
        com.opeshealth.platform.application.identity.BackendTokens backendTokens(org.springframework.core.env.Environment env) {
            return new com.opeshealth.platform.infrastructure.security.identity.BackendTokenService(env.getProperty("test.exchange-secret"), CLOCK, java.time.Duration.ofMinutes(5));
        }

        /** Stands in for the Keycloak decoder (keycloak mode only; firebase mode brings its own, D230): every token is refused, no realm exists in a test. */
        @Bean
        @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.security.mode", havingValue = "keycloak")
        JwtDecoder jwtDecoder() { return token -> { throw new BadJwtException("synthetic decoder accepts nothing"); }; }
    }

    private MockMvc start(Map<String, Object> props, String... profiles) {
        AnnotationConfigWebApplicationContext ctx = new AnnotationConfigWebApplicationContext();
        ctx.setServletContext(new MockServletContext());
        ctx.getEnvironment().setActiveProfiles(profiles);
        ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", props));
        ctx.register(App.class);
        open.add(ctx);
        ctx.refresh();
        return MockMvcBuilders.webAppContextSetup(ctx).apply(springSecurity()).build();
    }

    private static Map<String, Object> firebase() {
        return Map.of("opes.security.mode", "firebase", "opes.security.firebase-project-id", PROJECT, "opes.security.identity.claim-source", "membership");
    }

    private static String bearer(String sub) { return "Bearer " + token(google, sub, CLOCK.instant(), null); }

    @Test
    void membershipBridgeNothingIsReachableWithoutAVerifiedBearer() throws Exception {
        MockMvc mvc = start(firebase(), "prod");
        for (String h : new String[] {null, "", "Basic dXNlcjpwYXNz", "Token abc", "Bearer", "Bearer garbage", "ApiKey opk_live_x.y",
                "Bearer " + b64("{\"alg\":\"none\"}") + "." + b64("{\"sub\":\"uid-1\",\"aud\":\"" + PROJECT + "\",\"iss\":\"" + ISSUER + "\"}") + "."}) {
            var req = get("/api/v1/probe").header("X-Tenant-Id", "ten_a").header("X-User-Id", "uid-1").header("X-User-Role", "admin");
            if (h != null) req = req.header("Authorization", h);
            mvc.perform(req).andExpect(status().isUnauthorized()).andExpect(header().string("WWW-Authenticate", "Bearer"))
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json")).andExpect(jsonPath("$.detail").value("invalid or expired token"));
        }
        // a route that does not exist is not an oracle either
        mvc.perform(get("/api/v1/does-not-exist")).andExpect(status().isUnauthorized());
        // option B's open route is NOT open unless the exchange is enabled
        mvc.perform(post(TokenExchangeController.PATH)).andExpect(status().isUnauthorized());
        // health stays anonymous (no actuator in this slice, so 404: but never 401/403)
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isNotFound());
    }

    @Test
    void membershipBridgeBindsTheTenantFromTheMembershipOnly() throws Exception {
        MockMvc mvc = start(firebase(), "prod");
        MEMBERS.put("uid-1", new IdentityDirectory.Membership("ten_a", "active", Set.of("clinician"), Set.of("fac_1"), null, 1));
        mvc.perform(get("/api/v1/probe").header("Authorization", bearer("uid-1")).header("X-Tenant-Id", "ten_b").header("X-Facility-Id", "fac_9").header("X-User-Role", "saas_admin")
                        .param("tenant_id", "ten_b"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tenant").value("ten_a")).andExpect(jsonPath("$.actor").value("uid-1"))
                .andExpect(jsonPath("$.roles[0]").value("clinician")).andExpect(jsonPath("$.roles.length()").value(1)).andExpect(jsonPath("$.facilities[0]").value("fac_1"));
        // verified token, no membership / inactive / blocked tenant: 403 with the fixed body
        MEMBERS.put("uid-off", new IdentityDirectory.Membership("ten_a", "disabled", Set.of("admin"), Set.of("*"), null, 1));
        MEMBERS.put("uid-gone", new IdentityDirectory.Membership("ten_z", "active", Set.of("admin"), Set.of("*"), "deprovisioned", 1));
        for (String sub : List.of("uid-stranger", "uid-off", "uid-gone"))
            mvc.perform(get("/api/v1/probe").header("Authorization", bearer(sub))).andExpect(status().isForbidden()).andExpect(jsonPath("$.detail").value("this account has no access"));
        // the membership is read per request: disabling takes effect with the SAME, still valid token
        String sameToken = bearer("uid-1");
        mvc.perform(get("/api/v1/probe").header("Authorization", sameToken)).andExpect(status().isOk());
        MEMBERS.put("uid-1", new IdentityDirectory.Membership("ten_a", "suspended", Set.of("clinician"), Set.of("fac_1"), null, 2));
        mvc.perform(get("/api/v1/probe").header("Authorization", sameToken)).andExpect(status().isForbidden());
    }

    @Test
    void exchangeProviderOpensOnlyItsOwnRoute() throws Exception {
        Map<String, Object> props = new HashMap<>(firebase());
        props.put("opes.security.identity.exchange.enabled", "true");
        // without the signing secret (no BackendTokens bean) the application refuses to start
        assertThatThrownBy(() -> start(props, "prod")).rootCause().isInstanceOf(IllegalStateException.class).hasMessageContaining("signing-secret");
        props.put("test.exchange-secret", "synthetic-exchange-secret-0123456789abcdef");
        MockMvc mvc = start(props, "prod");
        MEMBERS.put("uid-1", new IdentityDirectory.Membership("ten_a", "active", Set.of("clinician"), Set.of("fac_1"), null, 1));
        // the exchange route is reachable without a bearer (it authenticates by its body); nothing else is
        mvc.perform(post(TokenExchangeController.PATH)).andExpect(status().isOk()).andExpect(jsonPath("$.reached").value(true));
        mvc.perform(get(TokenExchangeController.PATH)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/probe")).andExpect(status().isUnauthorized());
        // the raw upstream token is not an API bearer in this mode; the backend token is
        mvc.perform(get("/api/v1/probe").header("Authorization", bearer("uid-1"))).andExpect(status().isUnauthorized());
        var tokens = new com.opeshealth.platform.infrastructure.security.identity.BackendTokenService("synthetic-exchange-secret-0123456789abcdef", CLOCK, java.time.Duration.ofMinutes(5));
        String access = tokens.issue(new com.opeshealth.platform.application.identity.ExternalIdentity(ISSUER, "uid-1", false, Map.of()), MEMBERS.get("uid-1")).token();
        mvc.perform(get("/api/v1/probe").header("Authorization", "Bearer " + access)).andExpect(status().isOk()).andExpect(jsonPath("$.tenant").value("ten_a"));
        // a backend token minted for a membership that has since moved on is refused
        MEMBERS.put("uid-1", new IdentityDirectory.Membership("ten_a", "active", Set.of("admin"), Set.of("*"), null, 2));
        mvc.perform(get("/api/v1/probe").header("Authorization", "Bearer " + access)).andExpect(status().isUnauthorized());
    }

    @Test
    void permitAllCannotStartUnderAProductionProfile() {
        for (String profile : List.of("prod", "production", "staging"))
            for (Map<String, Object> props : List.<Map<String, Object>>of(Map.of(), Map.of("opes.security.mode", "disabled"), Map.of("opes.security.mode", "Firebase"),
                    Map.of("opes.security.mode", "off", "opes.security.environment", "demo")))
                assertThatThrownBy(() -> start(props, profile)).as("%s %s", profile, props).rootCause().isInstanceOf(IllegalStateException.class).hasMessageContaining("permit-all");
    }

    @Test
    void misconfiguredBridgeFailsStartup() {
        assertThatThrownBy(() -> start(Map.of("opes.security.mode", "keycloak", "opes.security.identity.claim-source", "header"), "prod")).rootCause().hasMessageContaining("claim-source");
        assertThatThrownBy(() -> start(Map.of("opes.security.mode", "keycloak", "opes.security.identity.exchange.enabled", "true"), "prod")).rootCause().hasMessageContaining("mode=firebase");
        assertThatThrownBy(() -> start(Map.of("opes.security.mode", "firebase", "opes.security.identity.claim-source", "membership"), "prod")).rootCause().hasMessageContaining("firebase-project-id");
        assertThatThrownBy(() -> start(Map.of("opes.security.mode", "firebase", "opes.security.firebase-project-id", PROJECT, "opes.security.identity.claim-source", "membership",
                "opes.security.firebase-jwks-uri", "https://keys.attacker.invalid/jwks.json"), "prod")).rootCause().hasMessageContaining("JWKS");
        assertThatThrownBy(() -> start(Map.of("opes.security.mode", "firebase", "opes.security.firebase-project-id", PROJECT, "opes.security.identity.claim-source", "membership",
                "opes.security.identity.blocked-tenant-statuses", "suspended"), "prod")).rootCause().hasMessageContaining("deprovisioned");
    }

    @Test
    void defaultChainsStillRequireAToken() throws Exception {
        // keycloak mode, bridge unset: the existing resource-server chain; a Firebase token is NOT accepted by it and the membership is not consulted
        MockMvc mvc = start(Map.of("opes.security.mode", "keycloak"), "prod");
        MEMBERS.put("uid-1", new IdentityDirectory.Membership("ten_a", "active", Set.of("admin"), Set.of("*"), null, 1));
        mvc.perform(get("/api/v1/probe").header("X-Tenant-Id", "ten_a")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/probe").header("Authorization", bearer("uid-1"))).andExpect(status().isUnauthorized());
        mvc.perform(post(TokenExchangeController.PATH)).andExpect(status().isUnauthorized());
        // firebase mode, bridge unset: the claim-based chain of D230/D231 (verified in FirebaseTokenTest); still nothing without a bearer,
        // and the membership-only route of option B stays closed
        MockMvc fb = start(Map.of("opes.security.mode", "firebase", "opes.security.firebase-project-id", PROJECT), "prod");
        fb.perform(get("/api/v1/probe").header("X-Tenant-Id", "ten_a")).andExpect(status().isUnauthorized());
        fb.perform(get("/api/v1/probe").header("Authorization", "Bearer garbage")).andExpect(status().isUnauthorized());
        fb.perform(post(TokenExchangeController.PATH)).andExpect(status().isUnauthorized());
    }

    @Test
    void keycloakTokenWithMembershipClaimSourceFailsClosedWithoutAMembership() throws Exception {
        // option C hardened: a Keycloak-verified token whose subject has no (or a conflicting) membership is refused with 403
        org.springframework.security.oauth2.jwt.Jwt jwt = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("t").header("alg", "RS256")
                .issuer("https://keycloak.example/realms/opes").subject("kc-1").claim("tenant_id", "ten_a").claim("realm_access", Map.of("roles", List.of("admin"))).build();
        MockMvc mvc = start(Map.of("opes.security.mode", "keycloak", "opes.security.identity.claim-source", "membership"), "prod");
        var asKeycloakUser = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt().jwt(jwt);
        mvc.perform(get("/api/v1/probe").with(asKeycloakUser)).andExpect(status().isForbidden());
        MEMBERS.put("kc-1", new IdentityDirectory.Membership("ten_b", "active", Set.of("clinician"), Set.of("fac_1"), null, 1));
        mvc.perform(get("/api/v1/probe").with(asKeycloakUser)).andExpect(status().isForbidden()); // token says ten_a, membership says ten_b
        MEMBERS.put("kc-1", new IdentityDirectory.Membership("ten_a", "active", Set.of("clinician"), Set.of("fac_1"), null, 1));
        mvc.perform(get("/api/v1/probe").with(asKeycloakUser)).andExpect(status().isOk()).andExpect(jsonPath("$.tenant").value("ten_a")).andExpect(jsonPath("$.roles[0]").value("clinician"));
    }

    @Test
    void legacyDemoModeWithoutAProfileIsUnchanged() throws Exception {
        // the shipped default (no profile, mode unset): permit-all for the local demo, exactly as before this change; no tenant context is invented
        MockMvc mvc = start(Map.of());
        mvc.perform(get("/api/v1/probe").header("X-Tenant-Id", "ten_a")).andExpect(status().isOk()).andExpect(jsonPath("$.tenant").doesNotExist());
    }
}
