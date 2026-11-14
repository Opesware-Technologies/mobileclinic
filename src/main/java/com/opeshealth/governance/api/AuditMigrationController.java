package com.opeshealth.governance.api;

import com.opeshealth.governance.application.AuditMigrationService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/**
 * Admin-only import of the legacy audit trail ({@code state.auditLogs}, {@code state.globalAuditLogs}) into the hash-chained audit tables (flag api.governance, D212).
 * Entries are appended through the live chain path; {@code dryRun=true} writes nothing and leaves the chain head unchanged.
 */
@RestController
@RequestMapping("/api/v1/governance/migrations/audit-entries")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class AuditMigrationController extends GovernanceApi {
    public record AuditMigrationRequest(String facilityId, boolean dryRun, AuditMigrationService.LegacyExport data) {}

    private final AuditMigrationService service;

    public AuditMigrationController(AuditMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody AuditMigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
