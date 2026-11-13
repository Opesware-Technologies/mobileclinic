package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.application.MigrationService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of a legacy browser export (the whole localStorage state JSON) into the typed tables. Idempotent; {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/patient-access/migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MigrationController extends PatientAccessApi {
    public record MigrationRequest(String facilityId, boolean dryRun, MigrationService.LegacyExport data) {}

    private final MigrationService service;

    public MigrationController(MigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public MigrationService.Report run(@RequestBody MigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
