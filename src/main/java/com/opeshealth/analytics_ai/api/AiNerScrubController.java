package com.opeshealth.analytics_ai.api;

import com.opeshealth.analytics_ai.application.AiNerScrubService;
import com.opeshealth.analytics_ai.application.AiNerScrubService.Outcome;
import com.opeshealth.analytics_ai.application.AiPorts.AiAuditPort;
import com.opeshealth.analytics_ai.application.AiPorts.AiDecisionRow;
import com.opeshealth.analytics_ai.application.AiAccessException;
import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API for AI NER Scrubbing and Human Review Decisions.
 * Gated by property opes.api.v1.enabled and per-tenant flag api.analytics_ai.
 */
@RestController
@RequestMapping("/api/v1/analytics-ai")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class AiNerScrubController {

    public record ScrubRequest(String rawText, String patientNameHint, String facilityId) {}

    public record DecisionRequest(String decision) {}

    private final AiNerScrubService scrubService;
    private final AiAuditPort audit;
    private final TenantFeatureFlags flags;

    public AiNerScrubController(AiNerScrubService scrubService, AiAuditPort audit, TenantFeatureFlags flags) {
        this.scrubService = scrubService;
        this.audit = audit;
        this.flags = flags;
    }

    /** Placeholder roles (owner decision, see docs/CLINICAL_REVIEW_TODO.md): TypeScript only required a signed-in user. */
    static final java.util.Set<String> USE_ROLES = java.util.Set.of("admin", "clinician");
    static final java.util.Set<String> READ_ROLES = java.util.Set.of("admin");

    public record DecisionView(String id, String facilityId, String actorId, String model, String requestHash, int redactionCount, String responseHash, String humanDecision, String decidedBy,
                               String decidedAt, String createdAt) {}

    public record DecisionPage(java.util.List<DecisionView> items, String nextCursor) {}

    private static void requireRole(TenantContext ctx, java.util.Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new AiAccessException("role not permitted");
    }

    private static String s(java.time.Instant i) { return i == null ? null : i.toString(); }

    private static DecisionView view(AiDecisionRow r) {
        return new DecisionView(r.auditId().toString(), r.facilityId(), r.actorId(), r.model(), r.requestHash(), r.redactionCount(), r.responseHash(), r.humanDecision(), r.decidedBy(), s(r.decidedAt()), s(r.createdAt()));
    }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, "api.analytics_ai")) {
            throw new DocumentStoreException(Kind.NOT_FOUND, "analytics_ai API not enabled for this tenant");
        }
        return ctx;
    }

    @PostMapping("/ner-scrub-requests")
    public Outcome requestScrub(@RequestBody ScrubRequest req) {
        TenantContext ctx = gate();
        requireRole(ctx, USE_ROLES);
        if (req == null || req.rawText() == null || req.rawText().isBlank()) throw new DocumentStoreException(Kind.INVALID, "rawText string is required");
        if (req.facilityId() != null && !ctx.canAccessFacility(req.facilityId())) throw new DocumentStoreException(Kind.FACILITY_FORBIDDEN, "facility not permitted");
        return scrubService.suggest(ctx, req.facilityId(), req.rawText(), req.patientNameHint());
    }

    @PutMapping("/ai-decisions/{id}")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void recordDecision(@PathVariable String id, @RequestBody DecisionRequest req) {
        TenantContext ctx = gate();
        requireRole(ctx, USE_ROLES);
        try {
            scrubService.recordHumanDecision(ctx, UUID.fromString(id), req.decision());
        } catch (IllegalArgumentException e) {
            throw new DocumentStoreException(Kind.INVALID, e.getMessage());
        } catch (IllegalStateException e) {
            UUID uuid = UUID.fromString(id);
            if (audit.find(ctx.tenantId(), uuid).isPresent()) throw new DocumentStoreException(Kind.IDEMPOTENCY_CONFLICT, "a human decision is already recorded and is final");
            throw new DocumentStoreException(Kind.NOT_FOUND, e.getMessage());
        }
    }

    @GetMapping("/ai-decisions")
    public DecisionPage listDecisions(@RequestParam(required = false) String humanDecision, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        requireRole(ctx, READ_ROLES);
        if (humanDecision != null && !humanDecision.equals("PENDING_HUMAN_REVIEW") && !AiNerScrubService.DECISIONS.contains(humanDecision)) throw new DocumentStoreException(Kind.INVALID, "invalid humanDecision");
        java.time.Instant before = null;
        UUID beforeId = null;
        if (cursor != null && !cursor.isBlank()) {
            try { int bar = cursor.indexOf('|'); before = java.time.Instant.parse(cursor.substring(0, bar)); beforeId = UUID.fromString(cursor.substring(bar + 1)); } catch (RuntimeException e) { throw new DocumentStoreException(Kind.INVALID, "invalid cursor"); }
        }
        int n = Math.max(1, Math.min(limit, 200));
        var rows = new java.util.ArrayList<>(audit.list(ctx.tenantId(), humanDecision, before, beforeId, n + 1));
        String next = null;
        if (rows.size() > n) { rows = new java.util.ArrayList<>(rows.subList(0, n)); next = rows.get(n - 1).createdAt() + "|" + rows.get(n - 1).auditId(); }
        return new DecisionPage(rows.stream().filter(r -> ctx.canAccessFacility(r.facilityId())).map(AiNerScrubController::view).toList(), next);
    }

    @GetMapping("/ai-decisions/{id}")
    public DecisionView getDecision(@PathVariable String id) {
        TenantContext ctx = gate();
        requireRole(ctx, READ_ROLES);
        UUID uuid;
        try { uuid = UUID.fromString(id); } catch (IllegalArgumentException e) { throw new DocumentStoreException(Kind.NOT_FOUND, "AI decision not found"); }
        return audit.find(ctx.tenantId(), uuid).filter(r -> ctx.canAccessFacility(r.facilityId())).map(AiNerScrubController::view).orElseThrow(() -> new DocumentStoreException(Kind.NOT_FOUND, "AI decision not found"));
    }
}
