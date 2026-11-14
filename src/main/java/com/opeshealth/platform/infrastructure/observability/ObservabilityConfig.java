package com.opeshealth.platform.infrastructure.observability;

import com.opeshealth.platform.application.OpesMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the {@link OpesMetrics} port to Micrometer when a registry exists (actuator is on the classpath), else the no-op (D270). */
@Configuration
public class ObservabilityConfig {
    @Bean
    @ConditionalOnMissingBean(OpesMetrics.class)
    OpesMetrics opesMetrics(ObjectProvider<MeterRegistry> registry) {
        MeterRegistry r = registry.getIfAvailable();
        return r == null ? OpesMetrics.NOOP : new MicrometerOpesMetrics(r);
    }

    /** Readiness member "migrations" (D272); the "db" member is Spring Boot's DataSource health indicator. */
    @Bean
    MigrationsHealthIndicator migrationsHealthIndicator(javax.sql.DataSource dataSource, ObjectProvider<org.flywaydb.core.Flyway> flyway,
            @org.springframework.beans.factory.annotation.Value("${opes.health.migrations.required:false}") boolean required) {
        return new MigrationsHealthIndicator(dataSource, flyway.getIfAvailable(), required);
    }
}
