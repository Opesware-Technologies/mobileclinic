package com.opeshealth.diagnostics.api;

import com.opeshealth.diagnostics.application.DiagnosticsMigrationService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of the legacy lab orders and radiology studies. Idempotent; {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/diagnostics/migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MigrationController extends DiagnosticsApi {
    public record MigrationRequest(String facilityId, boolean dryRun, DiagnosticsMigrationService.LegacyExport data) {}

    private final DiagnosticsMigrationService service;

    public MigrationController(DiagnosticsMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody MigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
