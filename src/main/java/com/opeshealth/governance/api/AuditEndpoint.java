package com.opeshealth.governance.api;

import com.opeshealth.governance.api.AuditDtos.*;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.domain.AuditEntries.Status;
import com.opeshealth.platform.application.TenantFeatureFlags;

/** Shared read logic of the two audit chains; subclasses only bind the paths (read-only: the trail is written by the services through {@code AuditTrail}). */
abstract class AuditEndpoint extends GovernanceApi {
    private final AuditService service;
    private final Chain chain;

    AuditEndpoint(AuditService service, TenantFeatureFlags flags, Chain chain) {
        super(flags);
        this.service = service;
        this.chain = chain;
    }

    AuditEntryPage doList(String action, String status, String actorId, String entityId, String cursor, int limit) {
        var page = service.list(gate(), chain, action, parse(status, Status::fromDb, "status"), actorId, entityId, cursor, bounded(limit));
        return new AuditEntryPage(page.items().stream().map(AuditDtos::view).toList(), page.nextCursor());
    }

    AuditEntryView doGet(String id) { return AuditDtos.view(service.get(gate(), chain, id)); }

    ChainVerificationView doVerify() { return AuditDtos.view(service.verify(gate(), chain)); }
}
