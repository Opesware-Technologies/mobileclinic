package com.opeshealth.orders_medication.application;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.domain.TenantContext;

/**
 * Scheduled form of {@link DispenseConsumer#drain}: runs once per tenant with a bounded batch, but ONLY for tenants that switched the module on
 * (flag {@code api.orders_medication}, default OFF). Without that gate a tenant that has no stock lots in PostgreSQL yet would collect a
 * shortfall row for every prescribed item.
 */
public class DispenseJob implements TenantJob {
    public static final String FLAG = "api.orders_medication";
    public static final String WORKFLOW_FLAG = "api.hospital_operations";
    private final DispenseConsumer consumer;
    private final TenantFeatureFlags flags;
    private final int batchSize;

    public DispenseJob(DispenseConsumer consumer, TenantFeatureFlags flags, int batchSize) {
        this.consumer = consumer; this.flags = flags; this.batchSize = batchSize;
    }

    @Override public String name() { return "orders_medication.dispense"; }

    @Override
    public int run(TenantContext ctx) {
        if (!flags.isEnabled(ctx, FLAG)) return 0;
        // real-workflow tenants deduct at dispense time (D373): the encounter events are consumed without deducting so nothing is applied twice or later
        boolean workflow = flags.isEnabled(ctx, WORKFLOW_FLAG);
        return consumer.drain(ctx, batchSize, !workflow).events();
    }
}
