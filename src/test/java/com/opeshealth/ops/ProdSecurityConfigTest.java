package com.opeshealth.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

/** D315: the shipped production overlay turns the launch hardening on and exposes only health and info (info needs a token, see HardeningWiringTest). */
class ProdSecurityConfigTest {
    private static Map<String, Object> load(String file) throws Exception {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader().load("t", new FileSystemResource(file));
        Map<String, Object> all = new HashMap<>();
        for (PropertySource<?> s : sources) {
            EnumerablePropertySource<?> e = (EnumerablePropertySource<?>) s;
            for (String n : e.getPropertyNames()) all.putIfAbsent(n, String.valueOf(e.getProperty(n)));
        }
        return all;
    }

    @Test
    void prodOverlayExposesOnlyHealthAndInfoAndKeepsDetailsHidden() throws Exception {
        Map<String, Object> p = load("config/application-prod.yml");
        Set<String> exposed = Set.of(String.valueOf(p.get("management.endpoints.web.exposure.include")).split("\\s*,\\s*"));
        assertThat(exposed).isSubsetOf("health", "info");
        assertThat(exposed).contains("health");
        assertThat(p).containsEntry("management.endpoint.health.show-details", "never");
        assertThat(p).containsEntry("management.endpoint.health.probes.enabled", "true");
        assertThat(p.keySet()).noneMatch(k -> k.startsWith("management.endpoint.") && !k.startsWith("management.endpoint.health."));
        assertThat(p).containsEntry("springdoc.swagger-ui.enabled", "false").containsEntry("springdoc.api-docs.enabled", "false").containsEntry("spring.h2.console.enabled", "false");
        assertThat(p).containsEntry("server.error.include-message", "never").containsEntry("server.error.include-stacktrace", "never").containsEntry("server.error.include-binding-errors", "never");
    }

    @Test
    void prodOverlayTurnsTheLaunchHardeningOn() throws Exception {
        Map<String, Object> p = load("config/application-prod.yml");
        assertThat(p).containsEntry("opes.security.auth-rate-limit.enabled", "true").containsEntry("opes.security.headers.hsts-enabled", "true");
        assertThat(Integer.parseInt(String.valueOf(p.get("opes.security.auth-rate-limit.max-failures-per-ip")))).isBetween(1, 100);
        assertThat(Integer.parseInt(String.valueOf(p.get("opes.security.auth-rate-limit.max-failures-per-credential")))).isBetween(1, 20);
        assertThat(String.valueOf(p.get("opes.cors.allowed-origins"))).doesNotContain("*"); // empty by default (placeholder), never a wildcard
        assertThat(p).containsEntry("opes.legacy.enabled", "false"); // the @CrossOrigin("*") legacy controllers are not even instantiated
    }

    @Test
    void shippedDefaultsBoundTheRequest() throws Exception {
        Map<String, Object> d = load("src/main/resources/application.yml");
        assertThat(Long.parseLong(String.valueOf(d.get("opes.http.max-body-bytes")))).isLessThanOrEqualTo(16L * 1024 * 1024);
        assertThat(Integer.parseInt(String.valueOf(d.get("spring.jackson.factory.constraints.read.max-nesting-depth")))).isLessThanOrEqualTo(100);
        assertThat(d).containsKey("spring.jackson.factory.constraints.read.max-token-count");
    }
}
