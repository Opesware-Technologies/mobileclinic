package com.opeshealth.public_health.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.public_health.application.AlertsMigrationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of legacy public-health alerts into the typed table (flag api.public_health). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/public-health/migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MigrationController extends PublicHealthApi {
    public record MigrationRequest(String facilityId, boolean dryRun, AlertsMigrationService.LegacyExport data) {}

    private final AlertsMigrationService service;

    public MigrationController(AlertsMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody MigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
