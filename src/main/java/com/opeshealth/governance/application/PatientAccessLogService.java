package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.domain.AuditEntries.Entry;
import com.opeshealth.governance.domain.AuditEntries.Status;
import com.opeshealth.patient_access.application.PortalService;
import com.opeshealth.patient_engagement.application.messaging.ChatDisclosureReports;
import com.opeshealth.platform.application.SensitiveReadAudit;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Patient portal "who viewed my record" (feat/audit-trail). Hidden (404) unless the tenant turned on {@code patient_access_log_visible} (default false).
 * Shows ROLE, FACILITY and TIME only: never staff ids or names (no policy switch for names exists yet). Merges sensitive reads of the patient, tenant-chain
 * audit entries naming the patient and Health Chat shares of the patient's data (purpose code and resolution, no recipients). The patient's own actions and
 * system jobs are left out. Cursor = the time of the last row returned (rows strictly older come next).
 */
public class PatientAccessLogService {
    public record Item(Instant at, String kind, String role, String facilityId, String purposeCode, String resolution) {}
    public record Page(List<Item> items, String nextCursor) {}

    private static final Set<String> HIDDEN_ROLE = Set.of("patient");

    private final PortalService portal;
    private final AuditService audit;
    private final AuditSettingsService settings;
    private final SensitiveReadAudit reads;
    private final ChatDisclosureReports disclosures;

    public PatientAccessLogService(PortalService portal, AuditService audit, AuditSettingsService settings, SensitiveReadAudit reads, ChatDisclosureReports disclosures) {
        this.portal = portal; this.audit = audit; this.settings = settings; this.reads = reads; this.disclosures = disclosures;
    }

    public Page accessLog(TenantContext ctx, String patientId, String cursor, int limit) {
        try {
            portal.requirePortalRole(ctx);
        } catch (com.opeshealth.patient_access.application.PatientAccessException e) { throw new GovernanceException(Kind.FORBIDDEN, "role not permitted"); }
        if (!settings.patientAccessLogVisible(ctx)) throw new GovernanceException(Kind.NOT_FOUND, "not available");
        try {
            portal.myPatient(ctx, patientId);   // linked to this patient, else 404
        } catch (com.opeshealth.patient_access.application.PatientAccessException e) { throw new GovernanceException(Kind.NOT_FOUND, "patient not found"); }
        Instant before;
        try { before = cursor == null || cursor.isBlank() ? null : Instant.parse(cursor); } catch (RuntimeException e) { throw new GovernanceException(Kind.INVALID, "invalid cursor"); }
        int n = Math.max(1, Math.min(limit, 100));
        List<Item> all = new ArrayList<>();
        for (var r : reads.readsForPatientPortal(ctx, patientId, before, n).items())
            if (!r.actorId().equals(ctx.actorId())) all.add(new Item(r.viewedAt(), "viewed", role(r.actorRoles()), r.facilityId(), null, null));
        Long seqBefore = null;
        for (Entry e : audit.entriesForPatientPortal(ctx, patientId, seqBefore, n * 2)) {
            if (before != null && !e.occurredAt().isBefore(before)) continue;
            if (e.actorId().equals(ctx.actorId()) || e.actorId().startsWith("system:") || e.status() != Status.SUCCESS) continue;
            if ("CHAT_SHARE_PATIENT_DATA".equals(e.action())) continue;   // shown from the disclosure log below
            all.add(new Item(e.occurredAt(), "recorded", role(e.actorRoles()), e.facilityId(), null, null));
        }
        if (disclosures != null) {
            var seen = new java.util.HashSet<String>();
            for (var d : disclosures.forPatientPortal(ctx, patientId, null, n * 3).items()) {
                if (before != null && !d.sharedAt().isBefore(before)) continue;
                if (seen.add(d.messageId() + "|" + d.recipientRole()))
                    all.add(new Item(d.sharedAt(), "shared", role(d.recipientRole()), d.facilityId(), d.purposeCode(), d.resolutionStatus()));
            }
        }
        all.sort(Comparator.comparing(Item::at).reversed());
        List<Item> page = all.size() > n ? all.subList(0, n) : all;
        String next = all.size() > n ? page.get(n - 1).at().toString() : null;
        return new Page(List.copyOf(page), next);
    }

    /** The first non-patient role of a sorted role list (no person identifiers). */
    static String role(String roles) {
        if (roles == null || roles.isBlank()) return null;
        for (String r : roles.split(",")) if (!r.isBlank() && !HIDDEN_ROLE.contains(r.strip())) return r.strip();
        return null;
    }
}
