package com.opeshealth.workforce.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.workforce.application.WorkforceMigrationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of legacy staff records and (recomputed, draft-only) payslips (flag api.workforce). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/workforce/migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MigrationController extends WorkforceApi {
    public record MigrationRequest(String facilityId, boolean dryRun, WorkforceMigrationService.LegacyExport data) {}

    private final WorkforceMigrationService service;

    public MigrationController(WorkforceMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody MigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
