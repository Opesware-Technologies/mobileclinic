package com.opeshealth.research_ctms.application;

import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.domain.TenantContext;
import java.util.Set;
import java.util.function.Predicate;

/** Per-tenant worker of the category export job engine. Registered only with {@code opes.jobs.enabled=true}; does nothing for a tenant with {@code api.export_jobs} OFF. */
public class CategoryExportJob implements TenantJob {
    public static final String NAME = "research_ctms.category_export_jobs";
    private final CategoryExportService service;
    private final Predicate<TenantContext> enabled;
    private final int batch;

    public CategoryExportJob(CategoryExportService service, Predicate<TenantContext> enabled, int batch) { this.service = service; this.enabled = enabled; this.batch = batch; }

    @Override public String name() { return NAME; }

    @Override
    public int run(TenantContext ctx) {
        if (!enabled.test(ctx)) return 0;
        return service.runQueued(new TenantContext(ctx.tenantId(), Set.of(TenantContext.ALL_FACILITIES), "system:category-export-jobs", Set.of("system"), false), Math.min(batch, 5));
    }
}
