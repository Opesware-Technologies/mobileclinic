package com.opeshealth.platform.application.push;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.domain.TenantContext;

/** Scheduled staff notification producer: one run per tenant, only when api.mobile_practitioner is ON (default OFF => nothing happens). */
public class StaffNotificationJob implements TenantJob {
    public static final String FLAG = "api.mobile_practitioner";
    private final StaffNotificationProducer producer;
    private final TenantFeatureFlags flags;
    private final int batchSize;

    public StaffNotificationJob(StaffNotificationProducer producer, TenantFeatureFlags flags, int batchSize) { this.producer = producer; this.flags = flags; this.batchSize = batchSize; }

    @Override public String name() { return "platform.staff_notifications"; }

    @Override
    public int run(TenantContext ctx) { return flags.isEnabled(ctx, FLAG) ? producer.run(ctx, batchSize) : 0; }
}
