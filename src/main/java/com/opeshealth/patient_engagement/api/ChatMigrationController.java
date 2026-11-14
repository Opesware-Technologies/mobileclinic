package com.opeshealth.patient_engagement.api;

import com.opeshealth.patient_engagement.application.ChatMigrationService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.migration.Reconciliation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only import of legacy staff chat messages into the typed chat table (flag api.patient_engagement). {@code dryRun=true} writes nothing. */
@RestController
@RequestMapping("/api/v1/patient-engagement/migrations/chat-messages")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ChatMigrationController extends EngagementApi {
    public record ChatMigrationRequest(String facilityId, boolean dryRun, ChatMigrationService.LegacyExport data) {}

    private final ChatMigrationService service;

    public ChatMigrationController(ChatMigrationService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public Reconciliation.Report run(@RequestBody ChatMigrationRequest in) {
        return service.run(gate(), in.facilityId(), in.data(), in.dryRun());
    }
}
