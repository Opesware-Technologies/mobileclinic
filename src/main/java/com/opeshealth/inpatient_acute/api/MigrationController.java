package com.opeshealth.inpatient_acute.api;

import com.opeshealth.inpatient_acute.application.InpatientMigrationService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of the legacy wards, beds, admissions and nursing notes. Idempotent; {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/inpatient-acute/migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MigrationController extends InpatientApi {
    public record MigrationRequest(String facilityId, boolean dryRun, InpatientMigrationService.LegacyExport data) {}

    private final InpatientMigrationService service;

    public MigrationController(InpatientMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody MigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
