package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;

/** A unit of background work executed once per tenant with a system {@link TenantContext}. The job opens its own tenant-scoped transactions and bounds its own batch. */
public interface TenantJob {
    /** Stable, low-cardinality name used in logs and metrics. */
    String name();

    /** @return number of items processed in this run (bounded by the job's batch size). */
    int run(TenantContext ctx);
}
