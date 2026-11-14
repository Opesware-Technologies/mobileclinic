package com.opeshealth.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

/**
 * The production overlay (config/application-prod.yml) loads with Spring Boot's own YAML loader (which rejects duplicate keys) and keeps the operability
 * settings of D274-D275: graceful shutdown with a bounded phase timeout, the scheduler waits for an in-flight job, probes on, and nothing exposed beyond
 * health and info.
 */
class ProdConfigTest {
    private static Map<String, Object> prod() throws Exception {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader().load("prod", new FileSystemResource("config/application-prod.yml"));
        Map<String, Object> all = new HashMap<>();
        for (PropertySource<?> s : sources) {
            EnumerablePropertySource<?> e = (EnumerablePropertySource<?>) s;
            for (String n : e.getPropertyNames()) all.putIfAbsent(n, String.valueOf(e.getProperty(n)));
        }
        return all;
    }

    @Test
    void prodOverlayLoadsAndKeepsTheOperabilitySettings() throws Exception {
        Map<String, Object> p = prod();
        assertThat(p).containsEntry("server.shutdown", "graceful");
        assertThat(p).containsEntry("spring.lifecycle.timeout-per-shutdown-phase", "30s");
        assertThat(p).containsEntry("spring.task.scheduling.shutdown.await-termination", "true");
        assertThat(p).containsEntry("management.endpoints.web.exposure.include", "health,info");
        assertThat(p).containsEntry("management.endpoint.health.show-details", "never");
        assertThat(p).containsEntry("management.endpoint.health.probes.enabled", "true");
        assertThat(p).containsEntry("opes.legacy.enabled", "false");
        assertThat(p).containsEntry("opes.security.mode", "keycloak");
        for (String l : new String[] {"org.springframework.web", "org.springframework.jdbc", "org.springframework.security", "org.postgresql", "org.hibernate.orm.jdbc.bind"}) {
            assertThat(p).as("D276: %s pinned at INFO", l).containsEntry("logging.level." + l, "INFO");
        }
    }
}
