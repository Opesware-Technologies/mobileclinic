package com.opeshealth.platform;

import static com.opeshealth.platform.SyntheticIdentity.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.identity.IdentityDirectory;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.security.KeycloakTokens;
import com.opeshealth.platform.infrastructure.security.SecurityConfig;
import com.opeshealth.platform.infrastructure.security.identity.IdentityProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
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
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/**
 * Keycloak as the primary broker (D1510-D1512), through the REAL SecurityConfig chain with synthetic RS256 keys and no network: token validation failures
 * (signature, alg, issuer, audience, expiry, not-before, missing sub), suspension / scope change / tenant block taking effect on the NEXT request, and
 * cross-tenant refusals (a token cannot name another tenant; a client-supplied tenant header is ignored).
 */
class KeycloakIdentityChainTest {
    static final String KC_ISSUER = "https://clinic.example/auth/realms/opes";
    static final String AUDIENCE = "opes-api";
    private static Key kc;
    private static Key rogue;
    private static final MutableClock CLOCK = new MutableClock(T0);
    private static final Map<String, IdentityDirectory.Membership> MEMBERS = new ConcurrentHashMap<>();
    private final List<AnnotationConfigWebApplicationContext> open = new java.util.ArrayList<>();

    @BeforeAll
    static void keys() {
        kc = newKey("kc-1");
        rogue = newKey("kc-1"); // same kid, different key: signature must fail
    }

    @AfterEach
    void close() {
        open.forEach(AnnotationConfigWebApplicationContext::close);
        MEMBERS.clear();
        CLOCK.set(T0);
        assertThat(TenantContextHolder.get()).isEmpty();
    }

    @RestController
    static class Probe {
        @GetMapping("/api/v1/probe")
        Map<String, Object> probe() {
            Optional<TenantContext> ctx = TenantContextHolder.get();
            Map<String, Object> out = new HashMap<>();
            out.put("tenant", ctx.map(TenantContext::tenantId).orElse(null));
            out.put("actor", ctx.map(TenantContext::actorId).orElse(null));
            out.put("roles", ctx.map(c -> List.copyOf(new java.util.TreeSet<>(c.roles()))).orElse(List.of()));
            out.put("facilities", ctx.map(c -> List.copyOf(new java.util.TreeSet<>(c.allowedFacilityIds()))).orElse(List.of()));
            return out;
        }
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @EnableConfigurationProperties(IdentityProperties.class)
    @Import({SecurityConfig.class, Probe.class})
    static class App {
        @Bean Clock clock() { return CLOCK; }

        @Bean IdentityDirectory identityDirectory() { return subject -> Optional.ofNullable(MEMBERS.get(subject)); }

        @Bean JwtDecoder jwtDecoder() { return KeycloakTokens.decoderForKey(kc.pub(), KC_ISSUER, AUDIENCE, CLOCK); }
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

    private MockMvc membership() { return start(Map.of("opes.security.mode", "keycloak", "opes.security.identity.claim-source", "membership", "opes.security.identity.blocked-tenant-statuses", "suspended,deprovisioned"), "prod"); }

    private static String kcToken(Key signer, String sub, String tenant, Consumer<JWTClaimsSet.Builder> tweak) {
        Instant now = CLOCK.instant();
        JWTClaimsSet.Builder b = new JWTClaimsSet.Builder().issuer(KC_ISSUER).audience(List.of(AUDIENCE, "account")).subject(sub)
                .issueTime(Date.from(now.minusSeconds(5))).expirationTime(Date.from(now.plusSeconds(300))).claim("tenant_id", tenant)
                .claim("allowed_facility_ids", List.of("fac_1")).claim("realm_access", Map.of("roles", List.of("clinician")));
        if (tweak != null) tweak.accept(b);
        return sign(signer, new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signer.kid()).build(), b.build());
    }

    private static String ok(String sub, String tenant) { return "Bearer " + kcToken(kc, sub, tenant, null); }

    private static void member(String sub, String tenant, String status, String tenantStatus, String... facilities) {
        MEMBERS.put(sub, new IdentityDirectory.Membership(tenant, status, Set.of("clinician"), Set.of(facilities), tenantStatus, 1));
    }

    @Test
    void tokenValidationFailuresAreAll401() throws Exception {
        MockMvc mvc = membership();
        member("u1", "ten_a", "active", "active", "fac_1");
        mvc.perform(get("/api/v1/probe").header("Authorization", ok("u1", "ten_a"))).andExpect(status().isOk()); // control: the good token works
        String hs = null;
        try {
            SignedJWT j = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), new JWTClaimsSet.Builder().issuer(KC_ISSUER).audience(AUDIENCE).subject("u1")
                    .expirationTime(Date.from(CLOCK.instant().plusSeconds(300))).claim("tenant_id", "ten_a").build());
            j.sign(new MACSigner(kc.pub().getEncoded())); // HS256 with the public key as the secret (algorithm confusion)
            hs = j.serialize();
        } catch (Exception e) { throw new IllegalStateException(e); }
        String none = new PlainJWT(new JWTClaimsSet.Builder().issuer(KC_ISSUER).audience(AUDIENCE).subject("u1").expirationTime(Date.from(CLOCK.instant().plusSeconds(300)))
                .claim("tenant_id", "ten_a").build()).serialize();
        Map<String, String> bad = new java.util.LinkedHashMap<>();
        bad.put("garbage", "garbage");
        bad.put("alg none", none);
        bad.put("alg HS256 confusion", hs);
        bad.put("signed by another key", kcToken(rogue, "u1", "ten_a", null));
        bad.put("wrong issuer", kcToken(kc, "u1", "ten_a", b -> b.issuer("https://evil.example/auth/realms/opes")));
        bad.put("other realm", kcToken(kc, "u1", "ten_a", b -> b.issuer("https://clinic.example/auth/realms/master")));
        bad.put("wrong audience (token for another client)", kcToken(kc, "u1", "ten_a", b -> b.audience("account")));
        bad.put("no audience", kcToken(kc, "u1", "ten_a", b -> b.audience((String) null)));
        bad.put("expired", kcToken(kc, "u1", "ten_a", b -> b.expirationTime(Date.from(CLOCK.instant().minusSeconds(120)))));
        bad.put("no expiry", kcToken(kc, "u1", "ten_a", b -> b.expirationTime(null)));
        bad.put("not yet valid", kcToken(kc, "u1", "ten_a", b -> b.notBeforeTime(Date.from(CLOCK.instant().plusSeconds(600)))));
        bad.put("no subject", kcToken(kc, "u1", "ten_a", b -> b.subject(null)));
        for (var e : bad.entrySet()) {
            mvc.perform(get("/api/v1/probe").header("Authorization", "Bearer " + e.getValue())).andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/api/v1/probe")).andExpect(status().isUnauthorized());
        // expiry is judged against the clock on every request: the good token dies when time passes
        String token = ok("u1", "ten_a");
        mvc.perform(get("/api/v1/probe").header("Authorization", token)).andExpect(status().isOk());
        CLOCK.plusSeconds(400);
        mvc.perform(get("/api/v1/probe").header("Authorization", token)).andExpect(status().isUnauthorized());
    }

    @Test
    void suspensionAndScopeChangesTakeEffectOnTheNextRequest() throws Exception {
        MockMvc mvc = membership();
        String token = ok("u1", "ten_a"); // ONE token for the whole test: nothing is re-issued
        member("u1", "ten_a", "active", "active", "fac_1", "fac_2");
        mvc.perform(get("/api/v1/probe").header("Authorization", token)).andExpect(status().isOk()).andExpect(jsonPath("$.facilities.length()").value(2));
        member("u1", "ten_a", "active", "active", "fac_1"); // facility removed
        mvc.perform(get("/api/v1/probe").header("Authorization", token)).andExpect(status().isOk()).andExpect(jsonPath("$.facilities.length()").value(1));
        member("u1", "ten_a", "suspended", "active", "fac_1"); // suspended
        mvc.perform(get("/api/v1/probe").header("Authorization", token)).andExpect(status().isForbidden());
        MEMBERS.remove("u1"); // deprovisioned
        mvc.perform(get("/api/v1/probe").header("Authorization", token)).andExpect(status().isForbidden());
        member("u1", "ten_a", "active", "suspended", "fac_1"); // user active again, tenant suspended
        mvc.perform(get("/api/v1/probe").header("Authorization", token)).andExpect(status().isForbidden());
        member("u1", "ten_a", "active", "active", "fac_1"); // restored
        mvc.perform(get("/api/v1/probe").header("Authorization", token)).andExpect(status().isOk());
    }

    @Test
    void crossTenantIdorIsRefused() throws Exception {
        MockMvc mvc = membership();
        member("alice", "ten_a", "active", "active", "fac_a");
        member("bob", "ten_b", "active", "active", "fac_b");
        // each user sees only their own tenant and facilities, whatever the client asks for in headers or query
        mvc.perform(get("/api/v1/probe").header("Authorization", ok("alice", "ten_a")).header("X-Tenant-Id", "ten_b").header("X-Facility-Id", "fac_b").param("tenantId", "ten_b"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tenant").value("ten_a")).andExpect(jsonPath("$.facilities[0]").value("fac_a")).andExpect(jsonPath("$.facilities.length()").value(1));
        mvc.perform(get("/api/v1/probe").header("Authorization", ok("bob", "ten_b"))).andExpect(status().isOk()).andExpect(jsonPath("$.tenant").value("ten_b"));
        // a token that CLAIMS tenant B for Alice (forged claim at the IdP, or a mapper error) conflicts with her membership: refused
        mvc.perform(get("/api/v1/probe").header("Authorization", ok("alice", "ten_b"))).andExpect(status().isForbidden());
        // with no tenant claim the membership alone decides (still ten_a, never anything a client sent)
        mvc.perform(get("/api/v1/probe").header("Authorization", "Bearer " + kcToken(kc, "alice", "ten_a", b -> b.claim("tenant_id", null))).header("X-Tenant-Id", "ten_b")).andExpect(status().isOk()).andExpect(jsonPath("$.tenant").value("ten_a"));
        // an unknown subject has no tenant at all
        mvc.perform(get("/api/v1/probe").header("Authorization", ok("mallory", "ten_a"))).andExpect(status().isForbidden());
    }

    @Test
    void tokenClaimSourceUsesSignedClaimsOnlyAndIgnoresHeaders() throws Exception {
        MockMvc mvc = start(Map.of("opes.security.mode", "keycloak"), "prod");
        mvc.perform(get("/api/v1/probe").header("Authorization", ok("u1", "ten_a")).header("X-Tenant-Id", "ten_b")).andExpect(status().isOk()).andExpect(jsonPath("$.tenant").value("ten_a"))
                .andExpect(jsonPath("$.roles[0]").value("clinician"));
        mvc.perform(get("/api/v1/probe").header("Authorization", "Bearer " + kcToken(kc, "u1", "ten_a", b -> b.claim("tenant_id", null)))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/probe").header("Authorization", "Bearer " + kcToken(kc, "u1", "ten_a", b -> b.claim("realm_access", Map.of("roles", List.of("root", "god")))))).andExpect(status().isOk())
                .andExpect(jsonPath("$.roles.length()").value(0)); // unknown roles dropped
    }

    @Test
    void realmIssuerWithoutAudienceRefusesToStartUnderProd() {
        assertThatThrownBy(() -> start(Map.of("opes.security.mode", "keycloak", "spring.security.oauth2.resourceserver.jwt.issuer-uri", KC_ISSUER), "prod"))
                .rootCause().hasMessageContaining("keycloak-audience");
    }

    @Test
    void validatorRequiresIssuerAndAudienceConfiguration() {
        assertThatThrownBy(() -> KeycloakTokens.validator(KC_ISSUER, " ", CLOCK)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> KeycloakTokens.validator(null, AUDIENCE, CLOCK)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> KeycloakTokens.decoder("http://clinic.example/auth/realms/opes", AUDIENCE, CLOCK)).isInstanceOf(IllegalStateException.class).hasMessageContaining("https");
    }
}
