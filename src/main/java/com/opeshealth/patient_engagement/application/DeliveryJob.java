package com.opeshealth.patient_engagement.application;

import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.domain.TenantContext;
import java.util.Set;

/** Per-tenant job: drains due deliveries (D442). Registered only with {@code opes.jobs.enabled=true}; does nothing for a tenant with {@code api.patient_engagement} OFF. */
public class DeliveryJob implements TenantJob {
    public static final String NAME = "patient_engagement.notification_delivery";
    private final DeliveryService service;
    private final java.util.function.Predicate<TenantContext> enabled;
    private final int batch;

    public DeliveryJob(DeliveryService service, java.util.function.Predicate<TenantContext> enabled, int batch) { this.service = service; this.enabled = enabled; this.batch = batch; }

    @Override public String name() { return NAME; }

    @Override
    public int run(TenantContext ctx) {
        if (!enabled.test(ctx)) return 0;
        TenantContext system = new TenantContext(ctx.tenantId(), Set.of(TenantContext.ALL_FACILITIES), "system:notification-delivery", Set.of("system"), false);
        var r = service.run(system, batch);
        return r.attempted();
    }
}
