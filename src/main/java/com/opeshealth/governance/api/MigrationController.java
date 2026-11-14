package com.opeshealth.governance.api;

import com.opeshealth.governance.application.GovernanceMigrationService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of legacy terminology, versioned forms, workflow rules and change requests (flag api.governance). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/governance/migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MigrationController extends GovernanceApi {
    public record MigrationRequest(boolean dryRun, GovernanceMigrationService.LegacyExport data) {}

    private final GovernanceMigrationService service;

    public MigrationController(GovernanceMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody MigrationRequest in) {
        return service.run(gate(), in.data(), in.dryRun());
    }
}
