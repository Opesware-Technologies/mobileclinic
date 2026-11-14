package com.opeshealth.outpatient_clinical.api;

import com.opeshealth.outpatient_clinical.application.OutpatientMigrationService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of the legacy offline state (preconsults, vitals, encounters, follow-ups) into the typed tables. Idempotent; {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/outpatient-clinical/migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MigrationController extends OutpatientApi {
    public record MigrationRequest(String facilityId, boolean dryRun, OutpatientMigrationService.LegacyExport data) {}

    private final OutpatientMigrationService service;

    public MigrationController(OutpatientMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody MigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
