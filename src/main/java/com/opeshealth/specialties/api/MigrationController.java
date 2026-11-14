package com.opeshealth.specialties.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.specialties.application.ProgramsMigrationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of legacy pregnancy and HIV/ART programme records into the typed tables (flag api.specialties). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/specialties/migrations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MigrationController extends SpecialtiesApi {
    public record MigrationRequest(String facilityId, boolean dryRun, ProgramsMigrationService.LegacyExport data) {}

    private final ProgramsMigrationService service;

    public MigrationController(ProgramsMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody MigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
