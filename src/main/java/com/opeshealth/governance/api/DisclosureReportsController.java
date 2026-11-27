package com.opeshealth.governance.api;

import com.opeshealth.governance.application.AuditActivityService;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.messaging.ChatDisclosureReports;
import com.opeshealth.patient_engagement.application.messaging.ChatDisclosures;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Health Chat disclosure reports: whose data was shared with whom, when, why, and whether the purpose was resolved. Roles: admin, auditor; caller's facilities.
 * Cursor-paginated; ?format=csv exports up to 1000 rows (audited EXPORT_DATA). Flag api.governance.
 */
@RestController
@RequestMapping("/api/v1/governance")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DisclosureReportsController extends GovernanceApi {
    public record DisclosureView(String id, String facilityId, String conversationId, String messageId, String discloserActor, String discloserRole, String recipientActor,
                                 String recipientRole, String patientId, String itemType, String itemId, String purposeCode, String purposeText, String sharedAt, String deliveredAt,
                                 String firstViewedAt, String acknowledgedAt, String resolutionStatus, String resolvedAt, String resolvedBy, String resolutionNote) {}
    public record DisclosurePage(List<DisclosureView> items, String nextCursor) {}

    private final ChatDisclosureReports reports;
    private final AuditActivityService activity;

    public DisclosureReportsController(ChatDisclosureReports reports, AuditActivityService activity, TenantFeatureFlags flags) {
        super(flags);
        this.reports = reports;
        this.activity = activity;
    }

    @GetMapping("/disclosures")
    public ResponseEntity<?> all(@RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String practitionerId,
                                 @RequestParam(required = false) String patientId, @RequestParam(required = false) String purpose, @RequestParam(required = false) String status,
                                 @RequestParam(required = false) String format, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = roleChecked();
        return run(ctx, new Filter(from, to, practitionerId, patientId, purpose, status), format, cursor, limit, "disclosures", "all");
    }

    @GetMapping("/patients/{patientId}/disclosures")
    public ResponseEntity<?> patient(@PathVariable String patientId, @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                     @RequestParam(required = false) String practitionerId, @RequestParam(required = false) String purpose, @RequestParam(required = false) String status,
                                     @RequestParam(required = false) String format, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = roleChecked();
        return run(ctx, new Filter(from, to, practitionerId, patientId, purpose, status), format, cursor, limit, "patient_disclosures", patientId);
    }

    @GetMapping("/actors/{actorId}/disclosures")
    public ResponseEntity<?> actor(@PathVariable String actorId, @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                   @RequestParam(required = false) String patientId, @RequestParam(required = false) String purpose, @RequestParam(required = false) String status,
                                   @RequestParam(required = false) String format, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = roleChecked();
        return run(ctx, new Filter(from, to, actorId, patientId, purpose, status), format, cursor, limit, "actor_disclosures", actorId);
    }

    private record Filter(String from, String to, String practitioner, String patientId, String purpose, String status) {}

    private TenantContext roleChecked() {
        TenantContext ctx = gate();
        try { reports.requireReportRole(ctx); } catch (EngagementException e) { throw new GovernanceException(Kind.FORBIDDEN, "role not permitted"); }
        return ctx;
    }

    private ResponseEntity<?> run(TenantContext ctx, Filter f, String format, String cursor, int limit, String kind, String subject) {
        boolean csv = AuditActivityController.csv(format);
        Instant from = AuditActivityController.instant(f.from(), "from"), to = AuditActivityController.instant(f.to(), "to");
        for (String v : new String[] {f.practitioner(), f.patientId()}) if (v != null && v.length() > 200) throw new GovernanceException(Kind.INVALID, "filter value too long");
        ChatDisclosures.Page page;
        try {
            page = reports.page(ctx, new ChatDisclosures.Filter(from, to, null, null, blank(f.practitioner()), blank(f.patientId()), blank(f.purpose()), blank(f.status()), null), cursor,
                    csv ? AuditActivityService.CSV_MAX : bounded(limit));
        } catch (EngagementException e) {
            throw new GovernanceException(e.kind() == EngagementException.Kind.FORBIDDEN ? Kind.FORBIDDEN : Kind.INVALID, e.getMessage());
        }
        List<DisclosureView> rows = page.items().stream().map(DisclosureReportsController::view).toList();
        if (csv) {
            StringBuilder b = new StringBuilder("id,sharedAt,facilityId,conversationId,messageId,discloserActor,discloserRole,recipientActor,recipientRole,patientId,itemType,itemId,purposeCode,purposeText,"
                    + "deliveredAt,firstViewedAt,acknowledgedAt,resolutionStatus,resolvedAt,resolvedBy,resolutionNote\n");
            for (DisclosureView d : rows) {
                Object[] r = {d.id(), d.sharedAt(), d.facilityId(), d.conversationId(), d.messageId(), d.discloserActor(), d.discloserRole(), d.recipientActor(), d.recipientRole(), d.patientId(),
                        d.itemType(), d.itemId(), d.purposeCode(), d.purposeText(), d.deliveredAt(), d.firstViewedAt(), d.acknowledgedAt(), d.resolutionStatus(), d.resolvedAt(), d.resolvedBy(), d.resolutionNote()};
                for (int k = 0; k < r.length; k++) { if (k > 0) b.append(','); b.append(AuditActivityService.cell(r[k])); }
                b.append('\n');
            }
            activity.auditExport(ctx, kind, subject.length() > 200 ? subject.substring(0, 200) : subject, rows.size());
            var resp = ResponseEntity.ok().contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + kind + ".csv\"").header("Cache-Control", "no-store");
            if (page.nextCursor() != null) resp = resp.header("X-Next-Cursor", page.nextCursor());
            return resp.body(b.toString());
        }
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(new DisclosurePage(rows, page.nextCursor()));
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.strip(); }
    private static String s(Instant i) { return i == null ? null : i.toString(); }

    static DisclosureView view(ChatDisclosures.Disclosure d) {
        return new DisclosureView(d.id(), d.facilityId(), d.conversationId(), d.messageId(), d.discloserActor(), d.discloserRole(), d.recipientActor(), d.recipientRole(), d.patientId(),
                d.itemType(), d.itemId(), d.purposeCode(), d.purposeText(), s(d.sharedAt()), s(d.deliveredAt()), s(d.firstViewedAt()), s(d.acknowledgedAt()), d.resolutionStatus(),
                s(d.resolvedAt()), d.resolvedBy(), d.resolutionNote());
    }
}
