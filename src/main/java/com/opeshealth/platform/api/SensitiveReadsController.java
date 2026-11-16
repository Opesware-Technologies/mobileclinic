package com.opeshealth.platform.api;

import com.opeshealth.platform.application.SensitiveReadAudit;
import com.opeshealth.platform.application.TenantContextHolder;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** W4 sensitive-read audit: who viewed which HIV / pregnancy / configured sensitive record. Read and configuration are admin-only; the log itself is append-only. */
@RestController
@RequestMapping("/api/v1/platform")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class SensitiveReadsController {
    public record ReadView(String id, String category, String recordKind, String recordId, String patientId, String actorId, String actorRoles, String facilityId, String access, Instant viewedAt) {}
    public record ReadPage(List<ReadView> items, String nextCursor) {}
    public record CategoryView(String recordKind, String category, boolean enabled, String changedBy, Instant changedAt) {}
    public record CategoriesView(List<CategoryView> categories) {}
    public record CategoryRequest(String recordKind, String category, Boolean enabled) {}

    private final SensitiveReadAudit service;

    public SensitiveReadsController(SensitiveReadAudit service) { this.service = service; }

    @GetMapping("/sensitive-reads")
    public ReadPage reads(@RequestParam(required = false) String patientId, @RequestParam(required = false) String category, @RequestParam(required = false) String actorId,
                          @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.reads(TenantContextHolder.require(), patientId, category, actorId, cursor, limit);
        return new ReadPage(p.items().stream().map(e -> new ReadView(e.id(), e.category(), e.recordKind(), e.recordId(), e.patientId(), e.actorId(), e.actorRoles(), e.facilityId(), e.access(), e.viewedAt())).toList(), p.nextCursor());
    }

    @GetMapping("/sensitive-categories")
    public CategoriesView categories() {
        return new CategoriesView(service.categories(TenantContextHolder.require()).stream().map(SensitiveReadsController::view).toList());
    }

    @PutMapping("/sensitive-categories")
    public CategoryView set(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody CategoryRequest in) {
        return view(service.setCategory(TenantContextHolder.require(), in.recordKind(), in.category(), in.enabled(), key));
    }

    private static CategoryView view(SensitiveReadAudit.Category c) { return new CategoryView(c.recordKind(), c.category(), c.enabled(), c.changedBy(), c.changedAt()); }
}
