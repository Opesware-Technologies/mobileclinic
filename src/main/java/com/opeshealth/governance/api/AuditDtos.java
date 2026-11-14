package com.opeshealth.governance.api;

import com.opeshealth.governance.domain.AuditEntries.Entry;
import com.opeshealth.governance.domain.AuditEntries.Verification;
import java.util.List;

/** Wire format of the audit API (OpenAPI schemas in openapi/opes-v1.json). Read-only: there is no request body, the audit trail cannot be written over HTTP. */
public final class AuditDtos {
    private AuditDtos() {}

    public record AuditEntryView(String id, long sequence, String timestamp, String facilityId, String facilityName, String actorId, String actorRoles, String action, String entityId, String details,
                                 String status, String previousHash, String entryHash) {}
    public record AuditEntryPage(List<AuditEntryView> items, String nextCursor) {}
    public record ChainVerificationView(boolean intact, long entries, Long firstBrokenSequence, String reason) {}

    public static AuditEntryView view(Entry e) {
        return new AuditEntryView(e.id(), e.seq(), e.occurredAt().toString(), e.facilityId(), e.facilityName(), e.actorId(), e.actorRoles(), e.action(), e.entityId(), e.details(), e.status().db(), e.prevHash(), e.entryHash());
    }

    public static ChainVerificationView view(Verification v) { return new ChainVerificationView(v.intact(), v.entries(), v.firstBrokenSeq(), v.reason()); }
}
