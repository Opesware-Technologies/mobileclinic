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

    /**
     * Spring-scheduled trigger; fixedDelay (not fixedRate) so a slow pass never overlaps itself. A {@link org.springframework.context.SmartLifecycle} in the
     * LATEST stop phase (D274): on shutdown the runner is told to stop before the web server drains and before the scheduler waits for the in-flight pass,
     * so a pass ends at the next tenant boundary (each tenant's work is its own transaction) instead of being cut mid-transaction.
     */
    public static class TenantJobScheduler implements org.springframework.context.SmartLifecycle {
        private final TenantJobRunner runner;
        private volatile boolean running;

        TenantJobScheduler(TenantJobRunner runner) { this.runner = runner; }

        @Scheduled(initialDelayString = "${opes.jobs.initial-delay-ms:10000}", fixedDelayString = "${opes.jobs.interval-ms:5000}")
        public void tick() { if (running) runner.runOnce(); }

        @Override public void start() { running = true; }

        @Override public void stop() { running = false; runner.stop(); }

        @Override public boolean isRunning() { return running; }

        /** Highest phase: stopped first on shutdown. */
        @Override public int getPhase() { return Integer.MAX_VALUE; }

        @PreDestroy
        void shutdown() { stop(); }
    }
}
