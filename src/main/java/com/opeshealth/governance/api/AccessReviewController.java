package com.opeshealth.governance.api;

import com.opeshealth.governance.application.AccessReviewService;
import com.opeshealth.governance.domain.Signatures.*;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Access-rights review (module 87, ISO/IEC 27001:2022 A.5.18). Flag api.access_review (default OFF => 404); admin only; the report is read-only. */
@RestController
@RequestMapping("/api/v1/governance/access-reviews")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class AccessReviewController extends TypedModuleApi {
    public record RowView(String subjectId, String roleKey, String roleName, String grantedAt, String grantedBy, List<String> permissions) {}
    public record ReportView(String generatedAt, int subjectCount, int assignmentCount, String reportHash, List<RowView> rows) {}
    public record AttestRequest(String decision, String comment, String reportHash) {}
    public record AttestationView(String id, long sequence, String reviewerId, String decision, String comment, String reportHash, int subjectCount, int assignmentCount, String attestedAt) {}
    public record AttestationPage(List<AttestationView> items, String nextCursor) {}

    private final AccessReviewService service;

    public AccessReviewController(AccessReviewService service, TenantFeatureFlags flags) { super(flags, "api.access_review"); this.service = service; }

    static AttestationView view(Attestation a) {
        return new AttestationView(a.id(), a.seq(), a.reviewerId(), a.decision(), a.comment(), a.reportHash(), a.subjectCount(), a.assignmentCount(), a.attestedAt().toString());
    }

    @GetMapping("/report")
    public Object report(@RequestParam(defaultValue = "json") String format) {
        var ctx = gate();
        if ("csv".equals(format)) return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv")).header("Content-Disposition", "attachment; filename=\"access-review.csv\"").body(service.csv(ctx));
        if (!"json".equals(format)) throw new com.opeshealth.governance.application.GovernanceException(com.opeshealth.governance.application.GovernanceException.Kind.INVALID, "format must be json or csv");
        AccessReport r = service.report(ctx);
        return new ReportView(r.generatedAt().toString(), r.subjectCount(), r.assignmentCount(), r.reportHash(),
                r.rows().stream().map(s -> new RowView(s.subjectId(), s.roleKey(), s.roleName(), s.grantedAt().toString(), s.grantedBy(), s.permissions())).toList());
    }

    @GetMapping("/attestations")
    public AttestationPage list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        int n = Math.max(1, Math.min(limit, 200));
        var items = service.attestations(gate(), cursor(cursor), n);
        return new AttestationPage(items.stream().map(AccessReviewController::view).toList(), items.size() == n ? String.valueOf(items.get(items.size() - 1).seq()) : null);
    }

    @PostMapping("/attestations")
    @ResponseStatus(HttpStatus.CREATED)
    public AttestationView attest(@RequestBody AttestRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return view(service.attest(ctx, in.decision(), in.comment(), in.reportHash(), key));
    }
}
