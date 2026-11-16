package com.opeshealth.platform.api;

import com.opeshealth.platform.application.RulePolicyService;
import com.opeshealth.platform.application.RulePolicyService.Version;
import com.opeshealth.platform.application.TenantContextHolder;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/**
 * Admin API of the versioned rule policies (D1200-D1210). Reads: admin, platform_admin, saas_admin, clinician. Proposals and decisions: admin or platform_admin, the role
 * checked before the body or path; a different admin must approve; Idempotency-Key is required; If-Match carries the version the caller saw.
 */
@RestController
@RequestMapping("/api/v1/platform/rule-policies")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class RulePolicyController {
    public record FamilyView(String family, String rule, int activeVersionNo, String activeLabel, int latestVersionNo, int pendingProposals) {}
    public record FamilyList(List<FamilyView> items) {}
    public record PolicyView(String family, String rule, int activeVersionNo, String activeLabel, boolean activeIsDefault, Map<String, Object> activeParams, Map<String, Object> defaultParams, String defaultLabel, int latestVersionNo) {}
    public record VersionView(String id, String family, int versionNo, String label, String signoffReference, Instant effectiveFrom, Instant appliesFrom, Map<String, Object> params, String status, String maker,
                              Instant proposedAt, String checker, Instant decidedAt, String decisionNote) {}
    public record VersionPage(List<VersionView> items, String nextCursor) {}
    public record ProposeRequest(String label, Instant effectiveFrom, String signoffReference, Map<String, Object> params) {}
    public record DecisionRequest(String note) {}

    private final RulePolicyService service;

    public RulePolicyController(RulePolicyService service) { this.service = service; }

    @GetMapping
    public FamilyList families() {
        return new FamilyList(service.list(TenantContextHolder.require()).stream().map(f -> new FamilyView(f.family(), f.rule(), f.activeVersionNo(), f.activeLabel(), f.latestVersionNo(), f.pendingProposals())).toList());
    }

    @GetMapping("/{family}")
    public PolicyView get(@PathVariable String family) {
        var d = service.get(TenantContextHolder.require(), family);
        return new PolicyView(d.family(), d.rule(), d.active().versionNo(), d.active().label(), d.active().isDefault(), d.activeParams(), d.defaults(), d.defaultLabel(), d.latestVersionNo());
    }

    @GetMapping("/{family}/versions")
    public VersionPage versions(@PathVariable String family, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.versions(TenantContextHolder.require(), family, cursor, limit);
        return new VersionPage(p.items().stream().map(RulePolicyController::view).toList(), p.nextCursor());
    }

    @PostMapping("/{family}/versions")
    public VersionView propose(@PathVariable String family, @RequestHeader("If-Match") long ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody ProposeRequest in) {
        return view(service.propose(TenantContextHolder.require(), family, in.label(), in.effectiveFrom(), in.signoffReference(), in.params(), ifMatch, key));
    }

    @PostMapping("/{family}/versions/{id}/approve")
    public VersionView approve(@PathVariable String family, @PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                               @RequestBody(required = false) DecisionRequest in) {
        return view(service.approve(TenantContextHolder.require(), family, id, in == null ? null : in.note(), ifMatch, key));
    }

    @PostMapping("/{family}/versions/{id}/reject")
    public VersionView reject(@PathVariable String family, @PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                              @RequestBody(required = false) DecisionRequest in) {
        return view(service.reject(TenantContextHolder.require(), family, id, in == null ? null : in.note(), ifMatch, key));
    }

    static VersionView view(Version v) {
        return new VersionView(v.id(), v.family(), v.versionNo(), v.label(), v.signoffReference(), v.effectiveFrom(), v.appliesFrom(), v.params(), v.status(), v.maker(), v.proposedAt(), v.checker(), v.decidedAt(), v.decisionNote());
    }
}
