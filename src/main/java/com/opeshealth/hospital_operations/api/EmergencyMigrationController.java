package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.EmergencyMigrationService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of legacy emergency broadcasts (localStorage history) into the typed tables (flag api.hospital_operations). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/hospital-operations/migrations/emergency-broadcasts")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class EmergencyMigrationController extends OperationsApi {
    public record EmergencyMigrationRequest(String facilityId, boolean dryRun, EmergencyMigrationService.LegacyExport data) {}

    private final EmergencyMigrationService service;

    public EmergencyMigrationController(EmergencyMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody EmergencyMigrationRequest in) { return service.run(gate(), in.facilityId(), in.data(), in.dryRun()); }
}
