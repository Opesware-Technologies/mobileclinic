package com.opeshealth.specialties.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.specialties.application.TbDotsMigrationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of the legacy TB DOTS list (localStorage mobileemr_tb_dots_v1) into the typed table (flag api.specialties). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/specialties/migrations/tb-dots")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TbDotsMigrationController extends SpecialtiesApi {
    public record TbMigrationRequest(String facilityId, boolean dryRun, TbDotsMigrationService.LegacyExport data) {}

    private final TbDotsMigrationService service;

    public TbDotsMigrationController(TbDotsMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody TbMigrationRequest in) { return service.run(gate(), in.facilityId(), in.data(), in.dryRun()); }
}
