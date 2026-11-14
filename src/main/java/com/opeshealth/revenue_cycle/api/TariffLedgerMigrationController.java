package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.revenue_cycle.application.TariffLedgerMigrationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of the legacy tariff price list and accounting journal (flag api.revenue_cycle). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/revenue-cycle/tariff-migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TariffLedgerMigrationController extends RevenueApi {
    public record TariffMigrationRequest(String facilityId, boolean dryRun, TariffLedgerMigrationService.LegacyExport data) {}

    private final TariffLedgerMigrationService service;

    public TariffLedgerMigrationController(TariffLedgerMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody TariffMigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
