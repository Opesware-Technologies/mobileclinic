package com.opeshealth.research_ctms.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.research_ctms.application.ResearchMigrationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of legacy licensing agreements, scrubbing log entries and de-identification pipelines (flag api.research_ctms; D214-D216). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/research-ctms/migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ResearchMigrationController extends ResearchApi {
    public record MigrationRequest(String facilityId, boolean dryRun, ResearchMigrationService.LegacyExport data) {}

    private final ResearchMigrationService service;

    public ResearchMigrationController(ResearchMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody MigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
