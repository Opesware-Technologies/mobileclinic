package com.opeshealth.analytics_ai.api;

import com.opeshealth.analytics_ai.application.AiSuggestionService;
import com.opeshealth.analytics_ai.application.AiSuggestionService.Suggestion;
import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 84 AI suggestions (flag api.ai_services, 404 when OFF; also needs the tenant's AI terms and a configured model). The text is scrubbed before any model call
 * and the suggestion stays PENDING_REVIEW until a clinician records ACCEPT / EDIT / REJECT through POST .../decisions with suggestionRef = the suggestion id.
 */
@RestController
@RequestMapping("/api/v1/analytics-ai/ai-services/suggestions")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class AiSuggestionsController {
    public record SuggestionRequest(String facilityId, String purpose, String text, String patientNameHint) {}
    public record SuggestionView(String id, String facilityId, String purpose, String modelName, String adapter, int redactionCount, String suggestion, String status, String requestedBy, String createdAt) {}

    private final AiSuggestionService service;

    public AiSuggestionsController(AiSuggestionService service) { this.service = service; }

    private static SuggestionView view(Suggestion s) {
        return new SuggestionView(s.id().toString(), s.facilityId(), s.purpose(), s.modelName(), s.adapter(), s.redactionCount(), s.text(), s.status(), s.requestedBy(), s.createdAt().toString());
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public SuggestionView create(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) SuggestionRequest in) {
        var ctx = TenantContextHolder.require();
        var r = in == null ? new SuggestionRequest(null, null, null, null) : in;
        return view(service.suggest(ctx, key, r.facilityId(), r.purpose(), r.text(), r.patientNameHint()));
    }

    @GetMapping("/{id}")
    public SuggestionView get(@PathVariable String id) {
        UUID uuid;
        try { uuid = UUID.fromString(id); } catch (IllegalArgumentException e) { throw new DocumentStoreException(Kind.NOT_FOUND, "AI suggestion not found"); }
        return view(service.get(TenantContextHolder.require(), uuid));
    }
}
