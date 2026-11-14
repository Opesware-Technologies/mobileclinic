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

    @GetMapping("/{reviewId}")
    public SyncReviewService.Item get(@PathVariable String reviewId) { return service.get(TenantContextHolder.require(), reviewId); }

    @PostMapping("/{reviewId}/resolution")
    public SyncReviewService.Item resolve(@PathVariable String reviewId, @RequestBody ResolveRequest in) {
        if (in == null || in.decision() == null) throw new com.opeshealth.platform.application.SyncReviewException(com.opeshealth.platform.application.SyncReviewException.Kind.INVALID, "decision is required");
        return service.resolve(TenantContextHolder.require(), reviewId, SyncReviewService.Decision.fromDb(in.decision()), in.note());
    }
}
