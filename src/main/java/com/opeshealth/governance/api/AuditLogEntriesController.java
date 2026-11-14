package com.opeshealth.governance.api;

import com.opeshealth.governance.api.AuditDtos.*;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Tenant audit trail (TypeScript AuditLogEntry). Read-only (POST /verifications only recomputes, it writes nothing), admin only. */
@RestController
@RequestMapping("/api/v1/governance/audit-log-entries")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class AuditLogEntriesController extends AuditEndpoint {
    public AuditLogEntriesController(AuditService service, TenantFeatureFlags flags) { super(service, flags, Chain.TENANT); }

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
