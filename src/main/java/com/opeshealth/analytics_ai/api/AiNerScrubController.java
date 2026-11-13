package com.opeshealth.analytics_ai.api;

import com.opeshealth.analytics_ai.application.AiNerScrubService;
import com.opeshealth.analytics_ai.application.AiNerScrubService.Outcome;
import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PathVariable;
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
    private final TenantFeatureFlags flags;

    public AiNerScrubController(AiNerScrubService scrubService, TenantFeatureFlags flags) {
        this.scrubService = scrubService;
        this.flags = flags;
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
        return scrubService.suggest(ctx, req.facilityId(), req.rawText(), req.patientNameHint());
    }

    @PutMapping("/ai-decisions/{id}")
    public void recordDecision(@PathVariable String id, @RequestBody DecisionRequest req) {
        TenantContext ctx = gate();
        try {
            scrubService.recordHumanDecision(ctx, UUID.fromString(id), req.decision());
        } catch (IllegalArgumentException e) {
            throw new DocumentStoreException(Kind.INVALID, e.getMessage());
        } catch (IllegalStateException e) {
            throw new DocumentStoreException(Kind.NOT_FOUND, e.getMessage());
        }
    }
}
