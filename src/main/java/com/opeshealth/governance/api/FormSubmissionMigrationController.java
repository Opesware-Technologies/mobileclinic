package com.opeshealth.governance.api;

import com.opeshealth.governance.application.FormSubmissionMigrationService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of legacy sealed form submissions into the typed governance table (flag api.governance). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/governance/migrations/form-submissions")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class FormSubmissionMigrationController extends GovernanceApi {
    public record FormSubmissionMigrationRequest(String facilityId, boolean dryRun, FormSubmissionMigrationService.LegacyExport data) {}

    private final FormSubmissionMigrationService service;

    public FormSubmissionMigrationController(FormSubmissionMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody FormSubmissionMigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
