package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.revenue_cycle.application.CashMigrationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/**
 * Admin-only import of legacy payer conventions, letters of guarantee (consumed amounts rebuilt as ledger entries) and CLOSED cashier shifts (flag api.revenue_cycle).
 * {@code dryRun=true} writes nothing. The invoice/payment import stays at {@code POST /api/v1/revenue-cycle/migrations}.
 */
@RestController
@RequestMapping("/api/v1/revenue-cycle/migrations/cash")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CashMigrationController extends RevenueApi {
    public record CashMigrationRequest(String facilityId, boolean dryRun, CashMigrationService.LegacyExport data) {}

    private final CashMigrationService service;

    public CashMigrationController(CashMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody CashMigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
