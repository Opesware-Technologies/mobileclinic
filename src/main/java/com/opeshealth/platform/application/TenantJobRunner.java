package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs every {@link TenantJob} once for each tenant. A failure in one tenant (or one job) is logged and isolated: the other tenants and jobs still
 * run. Logs carry tenant ids, job names and counts only (no payloads, no PII). {@link #stop()} makes an in-flight run finish the current tenant
 * and return, so a shutdown never starts new work. Jobs must be idempotent (outbox consumers dedupe on event id), so an overlapping or repeated run is safe.
 */
public class TenantJobRunner {
    private static final Logger LOG = LoggerFactory.getLogger(TenantJobRunner.class);
    /** Authenticated-identity stand-in for background work; matches DispenseConsumer.SYSTEM_ROLE. */
    public static final String SYSTEM_ROLE = "system";
    public static final String SYSTEM_ACTOR = "system:jobs";

    public record JobReport(String job, int tenantsRun, int tenantsFailed, int processed) {}

    private final TenantDirectory tenants;
    private final List<TenantJob> jobs;
    private final OpesMetrics metrics;
    private volatile boolean stopping;

    public TenantJobRunner(TenantDirectory tenants, List<TenantJob> jobs) {
        this(tenants, jobs, OpesMetrics.NOOP);
    }

    /** With metrics (D270): per-job run/failure counters and a duration timer, tagged by job name only (never the tenant). */
    public TenantJobRunner(TenantDirectory tenants, List<TenantJob> jobs, OpesMetrics metrics) {
        this.metrics = metrics == null ? OpesMetrics.NOOP : metrics;
        this.tenants = tenants;
        this.jobs = List.copyOf(jobs);
    }

    public void stop() { stopping = true; }

    /** One pass over all tenants and jobs. Never throws for a tenant or job failure. */
    public List<JobReport> runOnce() {
        Map<String, int[]> totals = new LinkedHashMap<>();   // job -> {run, failed, processed}
        for (TenantJob j : jobs) totals.put(j.name(), new int[3]);
        List<String> ids;
        try {
            ids = tenants.tenantIds();
        } catch (RuntimeException e) {
            LOG.error("tenant job run aborted: tenant listing failed ({})", e.getClass().getSimpleName());
            return report(totals);
        }
        for (String tenantId : ids) {
            if (stopping) { LOG.info("tenant job run interrupted by shutdown before tenant {}", tenantId); break; }
            TenantContext ctx = new TenantContext(tenantId, Set.of(TenantContext.ALL_FACILITIES), SYSTEM_ACTOR, Set.of(SYSTEM_ROLE), false);
            for (TenantJob j : jobs) {
                int[] t = totals.get(j.name());
                long t0 = System.nanoTime();
                try {
                    int n = j.run(ctx);
                    metrics.jobRun(j.name(), System.nanoTime() - t0, false);
                    t[0]++; t[2] += n;
                    if (n > 0) LOG.info("tenant job ok job={} tenant={} processed={}", j.name(), tenantId, n);
                } catch (RuntimeException e) {
                    metrics.jobRun(j.name(), System.nanoTime() - t0, true);
                    t[1]++;
                    // exception class only: messages can embed row data
                    LOG.warn("tenant job failed job={} tenant={} error={}", j.name(), tenantId, e.getClass().getSimpleName());
                }
            }
        }
        return report(totals);
    }

    private static List<JobReport> report(Map<String, int[]> totals) {
        List<JobReport> out = new ArrayList<>();
        totals.forEach((k, v) -> out.add(new JobReport(k, v[0], v[1], v[2])));
        return out;
    }
}
