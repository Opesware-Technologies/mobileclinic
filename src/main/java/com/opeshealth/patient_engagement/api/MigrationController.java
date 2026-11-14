package com.opeshealth.patient_engagement.api;

import com.opeshealth.patient_engagement.application.EngagementMigrationService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of legacy notification templates and the SMS log, never as "delivered" (flag api.patient_engagement). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/patient-engagement/migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MigrationController extends EngagementApi {
    public record MigrationRequest(String facilityId, boolean dryRun, EngagementMigrationService.LegacyExport data) {}

    private final EngagementMigrationService service;

    public MigrationController(EngagementMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody MigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
