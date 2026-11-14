package com.opeshealth.e2e;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.File;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.flywaydb.core.Flyway;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Whole Spring application on embedded PostgreSQL as the non-bypass app role, real (keycloak/JWT) security mode. */
@SpringBootTest(classes = E2eApp.class)
@AutoConfigureMockMvc
abstract class E2eBase {
    static final EmbeddedPostgres PG;
    static {
        try {
            PG = EmbeddedPostgres.builder().start();
            List<String> locations = new ArrayList<>();
            File root = new File(E2eBase.class.getResource("/db/migration").toURI());
            for (File d : Objects.requireNonNull(root.listFiles(File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
            Flyway.configure().dataSource(PG.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
            try (Connection c = PG.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
                s.execute("CREATE ROLE e2e_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
                s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_a','Tenant A'),('ten_b','Tenant B')");
            }
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> PG.getJdbcUrl("e2e_login", "postgres"));
        r.add("spring.datasource.username", () -> "e2e_login");
        r.add("spring.datasource.password", () -> "x");
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        r.add("spring.jpa.hibernate.ddl-auto", () -> "none");
        r.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        r.add("spring.flyway.enabled", () -> "false");
        r.add("opes.security.mode", () -> "keycloak");
        r.add("opes.security.environment", () -> "test");
        r.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", () -> "http://127.0.0.1:1/jwks");
        r.add("opes.api.v1.enabled", () -> "true");
        r.add("opes.sync.enabled", () -> "true");
        r.add("opes.api-keys.enabled", () -> "true");
    }
}
