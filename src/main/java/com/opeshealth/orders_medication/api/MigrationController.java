package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.application.StockMigrationService;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of the legacy pharmacy inventory into stock lots plus opening-balance ledger entries (flag api.orders_medication). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/orders-medication/migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MigrationController {
    public record MigrationRequest(String facilityId, boolean dryRun, String countId, StockMigrationService.LegacyExport data) {}

    private final StockMigrationService service;
    private final TenantFeatureFlags flags;

    public MigrationController(StockMigrationService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    @PostMapping
    public Reconciliation.Report run(@RequestBody MigrationRequest in) {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, StockController.FLAG)) throw new StockException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return service.run(ctx, in.facilityId(), in.data(), in.dryRun(), in.countId());
    }
}
