package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.revenue_cycle.application.BillingMigrationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of legacy invoices and payments into the typed billing tables (flag api.revenue_cycle). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/revenue-cycle/migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MigrationController extends RevenueApi {
    public record MigrationRequest(String facilityId, boolean dryRun, BillingMigrationService.LegacyExport data) {}

    private final BillingMigrationService service;

    public MigrationController(BillingMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody MigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
