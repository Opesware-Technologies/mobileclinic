package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.OperationsMigrationService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of legacy resources and bookings (flag api.hospital_operations). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/hospital-operations/migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MigrationController extends OperationsApi {
    public record MigrationRequest(String facilityId, boolean dryRun, OperationsMigrationService.LegacyExport data) {}

    private final OperationsMigrationService service;

    public MigrationController(OperationsMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody MigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
