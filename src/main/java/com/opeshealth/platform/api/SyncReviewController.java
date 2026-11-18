package com.opeshealth.platform.api;

import com.opeshealth.platform.application.SyncReviewService;
import com.opeshealth.platform.application.TenantContextHolder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only human review queue of the offline sync (D260). Product 'platform'. Registered only when opes.sync.enabled=true, like /api/v1/sync. */
@RestController
@RequestMapping("/api/v1/platform/sync-review")
@ConditionalOnProperty(name = "opes.sync.enabled", havingValue = "true")
public class SyncReviewController {
    public record ResolveRequest(String decision, String note) {}

    private final SyncReviewService service;

    public SyncReviewController(SyncReviewService service) { this.service = service; }

    @GetMapping
    public SyncReviewService.Page list(@RequestParam(required = false) String status, @RequestParam(required = false) String entity,
                                       @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.list(TenantContextHolder.require(), status, entity, cursor, limit);
    }

    @GetMapping("/health")
    public SyncReviewService.Health health() { return service.health(TenantContextHolder.require()); }

    @GetMapping("/{reviewId}")
    public org.springframework.http.ResponseEntity<SyncReviewService.Item> get(@PathVariable String reviewId) {
        SyncReviewService.Item it = service.get(TenantContextHolder.require(), reviewId);
        return org.springframework.http.ResponseEntity.ok().eTag(SyncReviewService.etag(it)).body(it);
    }

    @PostMapping("/{reviewId}/resolution")
    public org.springframework.http.ResponseEntity<SyncReviewService.Item> resolve(@PathVariable String reviewId, @RequestBody(required = false) ResolveRequest in,
            @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String idemKey) {
        var ctx = TenantContextHolder.require();
        // role BEFORE any body/header validation, so a refused role always gets 403
        if (SyncReviewService.ROLES.stream().noneMatch(ctx::hasRole)) throw new com.opeshealth.platform.application.SyncReviewException(com.opeshealth.platform.application.SyncReviewException.Kind.FORBIDDEN, "role not permitted");
        if (in == null || in.decision() == null) throw new com.opeshealth.platform.application.SyncReviewException(com.opeshealth.platform.application.SyncReviewException.Kind.INVALID, "decision is required");
        if (idemKey != null && (idemKey.isBlank() || idemKey.length() > 128)) throw new com.opeshealth.platform.application.SyncReviewException(com.opeshealth.platform.application.SyncReviewException.Kind.INVALID, "Idempotency-Key must be 1-128 characters");
        if (ifMatch != null) {
            SyncReviewService.Item cur = service.get(ctx, reviewId);
            // a repeat of an already-resolved item is answered idempotently by the service, so only a stale tag on a still-pending item is refused here
            if (!SyncReviewService.etag(cur).equals(ifMatch) && cur.resolution() == null)
                throw new com.opeshealth.platform.application.SyncReviewException(com.opeshealth.platform.application.SyncReviewException.Kind.PRECONDITION_FAILED, "If-Match does not match the current item version");
        }
        SyncReviewService.Item out = service.resolve(ctx, reviewId, SyncReviewService.Decision.fromDb(in.decision()), in.note());
        return org.springframework.http.ResponseEntity.ok().eTag(SyncReviewService.etag(out)).body(out);
    }
}
