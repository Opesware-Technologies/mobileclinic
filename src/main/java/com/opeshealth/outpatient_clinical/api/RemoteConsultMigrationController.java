package com.opeshealth.outpatient_clinical.api;

import com.opeshealth.outpatient_clinical.application.RemoteConsultMigrationService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/**
 * Admin-only import of legacy remote consultation requests (flag api.outpatient_clinical). {@code dryRun=true} writes nothing. The preconsult/vitals/encounter/
 * follow-up import stays at {@code POST /api/v1/outpatient-clinical/migrations}.
 */
@RestController
@RequestMapping("/api/v1/outpatient-clinical/migrations/remote-consults")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class RemoteConsultMigrationController extends OutpatientApi {
    public record RemoteConsultMigrationRequest(String facilityId, boolean dryRun, RemoteConsultMigrationService.LegacyExport data) {}

    private final RemoteConsultMigrationService service;

    public RemoteConsultMigrationController(RemoteConsultMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody RemoteConsultMigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
