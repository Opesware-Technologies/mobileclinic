package com.opeshealth.governance.api;

import com.opeshealth.governance.api.AuditDtos.*;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** SaaS platform audit trail (TypeScript PlatformGlobalAuditEntry). Read-only (POST /verifications only recomputes, it writes nothing), saas_admin only. */
@RestController
@RequestMapping("/api/v1/governance/platform-audit-entries")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PlatformAuditEntriesController extends AuditEndpoint {
    public PlatformAuditEntriesController(AuditService service, TenantFeatureFlags flags) { super(service, flags, Chain.PLATFORM); }

    @GetMapping
    public AuditEntryPage list(@RequestParam(required = false) String action, @RequestParam(required = false) String status, @RequestParam(required = false) String actorId,
                               @RequestParam(required = false) String entityId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return doList(action, status, actorId, entityId, cursor, limit);
    }

    @PostMapping("/verifications")
    public ChainVerificationView verify() { return doVerify(); }

    @GetMapping("/{id}")
    public AuditEntryView get(@PathVariable String id) { return doGet(id); }
}
