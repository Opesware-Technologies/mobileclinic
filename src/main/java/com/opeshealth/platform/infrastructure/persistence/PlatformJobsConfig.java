package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.MessagePublisherPort;
import com.opeshealth.platform.application.OutboxRelay;
import com.opeshealth.platform.application.TenantDirectory;
import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.application.TenantJobRunner;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Background jobs per tenant (outbox relay + any module {@link TenantJob}). OFF by default: nothing here exists unless
 * {@code opes.jobs.enabled=true}. The outbox relay job is added only when a {@link MessagePublisherPort} bean is configured.
 */
@Configuration
@ConditionalOnProperty(name = "opes.jobs.enabled", havingValue = "true")
public class PlatformJobsConfig {

    @Bean
    TenantDirectory tenantDirectory(JdbcTemplate jdbc) { return new JdbcTenantDirectory(jdbc); }

    @Bean
    TenantJobRunner tenantJobRunner(TenantDirectory directory, ObjectProvider<TenantJob> jobs, ObjectProvider<MessagePublisherPort> publisher,
            TenantScopedTransactions tx, JdbcTemplate jdbc, ObjectProvider<com.opeshealth.platform.application.OpesMetrics> metricsProvider, @Value("${opes.jobs.batch-size:100}") int batchSize) {
        com.opeshealth.platform.application.OpesMetrics metrics = metricsProvider.getIfAvailable(() -> com.opeshealth.platform.application.OpesMetrics.NOOP);
        List<TenantJob> all = new ArrayList<>(jobs.orderedStream().toList());
        publisher.ifAvailable(p -> {
            OutboxRelay relay = new OutboxRelay(tx, jdbc, p, batchSize, metrics);
            all.add(new TenantJob() {
                @Override public String name() { return "platform.outbox_relay"; }
                @Override public int run(TenantContext ctx) { return relay.relay(ctx); }
            });
        });
        return new TenantJobRunner(directory, all, metrics);
    }

    @Bean
    TenantJobScheduler tenantJobScheduler(TenantJobRunner runner) { return new TenantJobScheduler(runner); }

    /** Spring-scheduled trigger; fixedDelay (not fixedRate) so a slow pass never overlaps itself. */
    public static class TenantJobScheduler {
        private final TenantJobRunner runner;

        TenantJobScheduler(TenantJobRunner runner) { this.runner = runner; }

        @Scheduled(initialDelayString = "${opes.jobs.initial-delay-ms:10000}", fixedDelayString = "${opes.jobs.interval-ms:5000}")
        public void tick() { runner.runOnce(); }

        @PreDestroy
        void shutdown() { runner.stop(); }
    }
}
