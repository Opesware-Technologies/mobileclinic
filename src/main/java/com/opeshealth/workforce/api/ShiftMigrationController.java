package com.opeshealth.workforce.api;

import com.opeshealth.workforce.application.ShiftMigrationService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of legacy staff shifts into the typed shift table (flag api.workforce). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/workforce/migrations/staff-shifts")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ShiftMigrationController extends WorkforceApi {
    public record ShiftMigrationRequest(String facilityId, boolean dryRun, ShiftMigrationService.LegacyExport data) {}

    private final ShiftMigrationService service;

    public ShiftMigrationController(ShiftMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody ShiftMigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
