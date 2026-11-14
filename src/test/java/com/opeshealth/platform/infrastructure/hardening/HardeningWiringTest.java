package com.opeshealth.platform.infrastructure.hardening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.infrastructure.security.SecurityConfig;
import com.opeshealth.platform.infrastructure.security.identity.IdentityProperties;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** D314/D315: Jackson read constraints from the shipped application.yml, and the hardening filters in front of the REAL security chain (prod profile, keycloak). */
class HardeningWiringTest {
    // ---------------------------------------------------------------- D314 JSON bounds

    @Test
    void shippedJacksonConstraintsRejectDeepAndHugeDocuments() {
        new ApplicationContextRunner().withInitializer(new ConfigDataApplicationContextInitializer()).withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
                .run(ctx -> {
                    JsonMapper m = ctx.getBean(JsonMapper.class);
                    assertThat(m.readTree(nested(60)).isArray()).isTrue(); // legitimate nesting still works
                    assertThatThrownBy(() -> m.readTree(nested(65))).isInstanceOf(JacksonException.class);
                    assertThatThrownBy(() -> m.readTree(nested(100_000))).isInstanceOf(JacksonException.class); // would otherwise risk StackOverflowError
                    assertThat(m.readTree(flat(1000)).size()).isEqualTo(1000);
                    assertThatThrownBy(() -> m.readTree(flat(600_000))).isInstanceOf(JacksonException.class); // more than 500 000 tokens
                    assertThatThrownBy(() -> m.readTree("{\"a\":\"" + "x".repeat(6 * 1024 * 1024) + "\"}")).isInstanceOf(JacksonException.class);
                });
    }

    private static String nested(int depth) { return "[".repeat(depth) + "]".repeat(depth); }

    private static String flat(int n) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < n; i++) b.append(i == 0 ? "1" : ",1");
        return b.append(']').toString();
    }

    // ---------------------------------------------------------------- D312/D313/D310 in front of the real chain

    @RestController
    static class Probe {
        @GetMapping("/api/v1/probe")
        String probe() { return "ok"; }
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @EnableConfigurationProperties(IdentityProperties.class)
    @Import({SecurityConfig.class, HardeningConfig.class, Probe.class})
    static class App {
        @Bean
        JwtDecoder jwtDecoder() { return token -> { throw new BadJwtException("synthetic decoder accepts nothing"); }; }
    }

    private final List<AnnotationConfigWebApplicationContext> open = new ArrayList<>();

    @AfterEach
    void close() { open.forEach(AnnotationConfigWebApplicationContext::close); }

    private MockMvc start(Map<String, Object> extra) {
        Map<String, Object> props = new HashMap<>(Map.of("opes.security.mode", "keycloak", "opes.security.headers.hsts-enabled", "true",
                "opes.security.auth-rate-limit.enabled", "true", "opes.security.auth-rate-limit.max-failures-per-ip", "3",
                "opes.security.auth-rate-limit.max-failures-per-credential", "50"));
        props.putAll(extra);
        AnnotationConfigWebApplicationContext ctx = new AnnotationConfigWebApplicationContext();
        ctx.setServletContext(new MockServletContext());
        ctx.getEnvironment().setActiveProfiles("prod");
        ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", props));
        ctx.register(App.class);
        open.add(ctx);
        ctx.refresh();
        @SuppressWarnings("unchecked")
        List<FilterRegistrationBean<?>> regs = new ArrayList<>((java.util.Collection<FilterRegistrationBean<?>>) (java.util.Collection<?>) ctx.getBeansOfType(FilterRegistrationBean.class).values());
        regs.sort(Comparator.comparingInt(FilterRegistrationBean::getOrder));
        jakarta.servlet.Filter[] filters = regs.stream().map(FilterRegistrationBean::getFilter).toArray(jakarta.servlet.Filter[]::new);
        return MockMvcBuilders.webAppContextSetup(ctx).addFilters(filters).apply(springSecurity()).build();
    }

    @Test
    void unauthenticatedRepliesCarryHeadersAndRepeatedFailuresAreThrottled() throws Exception {
        MockMvc mvc = start(Map.of());
        for (int i = 0; i < 3; i++)
            mvc.perform(get("/api/v1/probe").header("Authorization", "Bearer bad" + i)).andExpect(status().isUnauthorized())
                    .andExpect(header().string("Strict-Transport-Security", SecurityHeadersFilter.HSTS)).andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().exists("X-Correlation-Id")).andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get("/api/v1/probe").header("Authorization", "Bearer bad9")).andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "300"))
                .andExpect(header().exists("X-Correlation-Id"));
    }

    @Test
    void throttleIsOffUnlessEnabled() throws Exception {
        MockMvc mvc = start(Map.of("opes.security.auth-rate-limit.enabled", "false"));
        for (int i = 0; i < 10; i++) mvc.perform(get("/api/v1/probe")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- D315 actuator

    @Test
    void onlyHealthIsAnonymousEverythingElseNeedsAToken() throws Exception {
        MockMvc mvc = start(Map.of("opes.security.auth-rate-limit.enabled", "false"));
        for (String p : List.of("/actuator/info", "/actuator/metrics", "/actuator/prometheus", "/actuator/env", "/actuator/beans", "/actuator/heapdump", "/actuator/loggers", "/actuator"))
            mvc.perform(get(p)).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isNotFound()); // no actuator in this slice: reached, never 401/403
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isNotFound());
    }
}
