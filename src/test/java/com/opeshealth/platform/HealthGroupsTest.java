package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.platform.infrastructure.observability.ObservabilityConfig;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.availability.ApplicationAvailabilityAutoConfiguration;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.autoconfigure.actuate.endpoint.AvailabilityProbesAutoConfiguration;
import org.springframework.boot.health.autoconfigure.actuate.endpoint.HealthEndpointAutoConfiguration;
import org.springframework.boot.health.autoconfigure.application.AvailabilityHealthContributorAutoConfiguration;
import org.springframework.boot.health.autoconfigure.contributor.HealthContributorAutoConfiguration;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.jdbc.autoconfigure.health.DataSourceHealthContributorAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** D272: readiness = DB + migrations and goes DOWN (without crashing) when the DataSource is broken; liveness stays UP. */
class HealthGroupsTest {

    private static org.springframework.boot.test.context.runner.WebApplicationContextRunner runner(DataSource ds) {
        return new org.springframework.boot.test.context.runner.WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ApplicationAvailabilityAutoConfiguration.class, HealthContributorAutoConfiguration.class, org.springframework.boot.health.autoconfigure.registry.HealthContributorRegistryAutoConfiguration.class,
                        HealthEndpointAutoConfiguration.class, AvailabilityHealthContributorAutoConfiguration.class, AvailabilityProbesAutoConfiguration.class,
                        DataSourceHealthContributorAutoConfiguration.class))
                .withUserConfiguration(ObservabilityConfig.class)
                .withBean(DataSource.class, () -> ds)
                .withPropertyValues("management.endpoint.health.probes.enabled=true", "management.endpoints.web.exposure.include=health",
                        "management.endpoint.health.group.liveness.include=livenessState,ping",
                        "management.endpoint.health.group.readiness.include=readinessState,db,migrations");
    }

    /** What SpringApplication publishes once a real app has started; the context runner does not do it by itself. */
    private static HealthEndpoint started(org.springframework.context.ApplicationContext ctx) {
        org.springframework.boot.availability.AvailabilityChangeEvent.publish(ctx, org.springframework.boot.availability.LivenessState.CORRECT);
        org.springframework.boot.availability.AvailabilityChangeEvent.publish(ctx, org.springframework.boot.availability.ReadinessState.ACCEPTING_TRAFFIC);
        return ctx.getBean(HealthEndpoint.class);
    }

    @Test
    void brokenDataSourceFailsReadinessButNotLiveness() {
        // nothing listens on port 1: every connection attempt fails
        DataSource broken = new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:1/none?connectTimeout=1", "x", "x");
        runner(broken).run(ctx -> {
            assertThat(ctx).hasNotFailed();
            HealthEndpoint health = started(ctx);
            assertThat(health.healthForPath("liveness").getStatus()).isEqualTo(Status.UP);
            assertThat(health.healthForPath("readiness").getStatus()).isEqualTo(Status.DOWN);
        });
    }

    @Test
    void healthyMigratedDatabaseIsReady() throws Exception {
        try (EmbeddedPostgres pg = EmbeddedPostgres.builder().start()) {
            Flyway.configure().dataSource(pg.getPostgresDatabase()).locations("classpath:db/migration/platform").load().migrate();
            runner(pg.getPostgresDatabase()).withPropertyValues("opes.health.migrations.required=true").run(ctx -> {
                HealthEndpoint health = started(ctx);
                assertThat(health.healthForPath("readiness").getStatus()).isEqualTo(Status.UP);
                assertThat(health.healthForPath("liveness").getStatus()).isEqualTo(Status.UP);
                assertThat(health.healthForPath("migrations").getStatus()).isEqualTo(Status.UP);
            });
            // a failed migration row turns readiness DOWN
            try (var c = pg.getPostgresDatabase().getConnection(); var s = c.createStatement()) {
                s.execute("update flyway_schema_history set success = false where installed_rank = (select max(installed_rank) from flyway_schema_history)");
            }
            runner(pg.getPostgresDatabase()).run(ctx ->
                    assertThat(started(ctx).healthForPath("readiness").getStatus()).isEqualTo(Status.DOWN));
        }
    }
}
