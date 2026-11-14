package com.opeshealth.governance.api;

import com.opeshealth.governance.domain.AuditEntries.Entry;
import com.opeshealth.governance.domain.AuditEntries.Verification;
import java.util.List;

/** Wire format of the audit API (OpenAPI schemas in openapi/opes-v1.json). Read-only: entries are written only by the server (live actions, and the admin legacy import of D212). */
public final class AuditDtos {
    private AuditDtos() {}

    public record AuditEntryView(String id, long sequence, String timestamp, String facilityId, String facilityName, String actorId, String actorRoles, String action, String entityId, String details,
                                 String status, String previousHash, String entryHash, String legacyId, String legacyActorName) {}
    public record AuditEntryPage(List<AuditEntryView> items, String nextCursor) {}
    public record ChainVerificationView(boolean intact, long entries, Long firstBrokenSequence, String reason) {}

    public static AuditEntryView view(Entry e) {
        return new AuditEntryView(e.id(), e.seq(), e.occurredAt().toString(), e.facilityId(), e.facilityName(), e.actorId(), e.actorRoles(), e.action(), e.entityId(), e.details(), e.status().db(), e.prevHash(), e.entryHash(), e.legacyId(), e.legacyActorName());
    }

    public static ChainVerificationView view(Verification v) { return new ChainVerificationView(v.intact(), v.entries(), v.firstBrokenSeq(), v.reason()); }
}
