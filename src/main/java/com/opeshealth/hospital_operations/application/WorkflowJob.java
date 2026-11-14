package com.opeshealth.hospital_operations.application;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.domain.TenantContext;

/**
 * Scheduled form of the workflow hand-offs: one run per tenant, ONLY for tenants that switched the workflow on (flag {@code api.hospital_operations}, default OFF => nothing happens).
 * Charges are only produced when the tenant also has {@code api.revenue_cycle} ON (otherwise the charge-producing events stay unconsumed until it is).
 */
public class WorkflowJob implements TenantJob {
    public static final String FLAG = "api.hospital_operations";
    public static final String REVENUE_FLAG = "api.revenue_cycle";
    private final WorkflowConsumer consumer;
    private final BedDayService bedDays;
    private final TenantFeatureFlags flags;
    private final int batchSize;

    public WorkflowJob(WorkflowConsumer consumer, BedDayService bedDays, TenantFeatureFlags flags, int batchSize) { this.consumer = consumer; this.bedDays = bedDays; this.flags = flags; this.batchSize = batchSize; }

    @Override public String name() { return "hospital_operations.workflow"; }

    @Override
    public int run(TenantContext ctx) {
        if (!flags.isEnabled(ctx, FLAG)) return 0;
        boolean revenue = flags.isEnabled(ctx, REVENUE_FLAG);
        int n = consumer.drain(ctx, batchSize, revenue).events();
        if (revenue) n += bedDays.run(ctx, batchSize);
        return n;
    }
}
