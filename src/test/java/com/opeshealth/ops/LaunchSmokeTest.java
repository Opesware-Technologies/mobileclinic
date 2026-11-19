package com.opeshealth.ops;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.OpesHealthPlatformApplication;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * D393 launch smoke: the REAL application class boots with the PRODUCTION profile and the shipped overlay (config/application-prod.yml, exactly as
 * the Dockerfile places it) against PostgreSQL migrated out of band by the owner, connecting as a NOBYPASSRLS non-owner login role. Every required
 * ${...} is supplied with a synthetic value. Liveness and readiness answer UP over a real HTTP port, the details stay hidden, and nothing beyond
 * health/info is exposed. Then the context closes (graceful shutdown path).
 */
class LaunchSmokeTest {
    @Test
    void prodProfileBootsAndAnswersLivenessAndReadiness() throws Exception {
        try (EmbeddedPostgres pg = EmbeddedPostgres.builder().start()) {
            List<String> locations = new ArrayList<>();
            File root = new File(LaunchSmokeTest.class.getResource("/db/migration").toURI());
            for (File d : Objects.requireNonNull(root.listFiles(File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
            Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();   // owner step (runbook 3)
            try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
                s.execute("CREATE ROLE smoke_login LOGIN PASSWORD 'smoke-local-only' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            }
            String secret = Base64.getEncoder().encodeToString("synthetic-smoke-secret-0123456789abcdef".getBytes());
            ConfigurableApplicationContext ctx = new SpringApplicationBuilder(OpesHealthPlatformApplication.class)
                    .profiles("prod")
                    .properties(
                            "spring.config.additional-location=optional:file:config/",
                            "server.port=0",
                            "OPES_DB_URL=" + pg.getJdbcUrl("smoke_login", "postgres"),
                            "OPES_DB_USER=smoke_login",
                            "OPES_DB_PASSWORD=smoke-local-only",
                            "OPES_JWT_ISSUER_URI=https://127.0.0.1:1/realms/smoke",   // prod requires an https issuer (KeycloakTokens.requireHttps); nothing is fetched at boot
                            "OPES_KEYCLOAK_AUDIENCE=opes-api",   // required in prod since D1510 (a deploy must set it too)
                            "OPES_SECURITY_STEP_UP_SECRET=" + secret,
                            "EXPORT_HMAC_MASTER_SECRET=" + secret)
                    .run();
            try {
                assertThat(ctx.getEnvironment().getActiveProfiles()).contains("prod");
                assertThat(ctx.getEnvironment().getProperty("server.shutdown")).isEqualTo("graceful");   // the overlay was really loaded
                int port = ((WebServerApplicationContext) ctx).getWebServer().getPort();
                HttpClient http = HttpClient.newHttpClient();
                for (String p : List.of("/actuator/health/liveness", "/actuator/health/readiness")) {
                    HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + p)).GET().build(), HttpResponse.BodyHandlers.ofString());
                    assertThat(r.statusCode()).as(p).isEqualTo(200);
                    assertThat(r.body()).as(p).contains("\"UP\"").doesNotContain("components").doesNotContain("details");
                }
                // nothing beyond health/info is exposed in prod
                for (String p : List.of("/actuator/metrics", "/actuator/prometheus", "/actuator/env", "/actuator/beans")) {
                    HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + p)).GET().build(), HttpResponse.BodyHandlers.ofString());
                    assertThat(r.statusCode()).as(p).isIn(401, 403, 404);
                }
            } finally {
                ctx.close();
            }
        }
    }
}
