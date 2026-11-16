package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.RxLegacyMigrationService;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only mapping of the two old generic prescription tables into the new order records, with provenance (flag api.orders_medication). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/orders-medication/migrations/prescription-orders")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class RxMigrationController {
    public record RxMigrationRequest(boolean dryRun) {}

    private final RxLegacyMigrationService service;
    private final TenantFeatureFlags flags;

    public RxMigrationController(RxLegacyMigrationService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    @PostMapping
    public Reconciliation.Report run(@RequestBody(required = false) RxMigrationRequest in) {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, StockController.FLAG)) throw new StockException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return service.run(ctx, in != null && in.dryRun());
    }
}
