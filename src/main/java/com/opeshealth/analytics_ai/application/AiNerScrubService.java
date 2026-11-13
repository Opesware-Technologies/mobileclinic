package com.opeshealth.analytics_ai.application;

import com.opeshealth.analytics_ai.application.AiPorts.AiAuditPort;
import com.opeshealth.analytics_ai.application.AiPorts.AiModelPort;
import com.opeshealth.analytics_ai.domain.RegexScrubber;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;

/**
 * Server-side NER scrubbing assisted by an AI model. Order is fixed and enforced here:
 * tenant AI flag -> mandatory stage-1 regex scrub -> model call with SCRUBBED text only -> re-scrub of the output ->
 * audit row (hashes only) -> human decision recorded later. Model name comes from configuration (OPES_AI_MODEL).
 */
public class AiNerScrubService {

    public static final Set<String> DECISIONS = Set.of("ACCEPTED", "REJECTED", "EDITED");

    public record Outcome(UUID auditId, String scrubbedInput, String suggestion, int redactionCount) {}

    public static class AiDisabledException extends RuntimeException {
        public AiDisabledException(String m) { super(m); }
    }

    private final TenantFeatureFlags flags;
    private final AiModelPort model;
    private final AiAuditPort audit;
    private final String modelName;

    public AiNerScrubService(TenantFeatureFlags flags, AiModelPort model, AiAuditPort audit, String modelName) {
        this.flags = flags;
        this.model = model;
        this.audit = audit;
        this.modelName = modelName;
    }

    public Outcome suggest(TenantContext ctx, String facilityId, String rawText, String patientNameHint) {
        if (modelName == null || modelName.isBlank()) {
            throw new IllegalStateException("OPES_AI_MODEL is not configured");
        }
        if (!flags.aiEnabled(ctx)) {
            throw new AiDisabledException("AI is disabled for this tenant (terms not signed)");
        }
        RegexScrubber.Result stage1 = RegexScrubber.scrub(rawText, patientNameHint);
        String suggestion = model.complete(modelName, stage1.scrubbedText());
        String safeSuggestion = RegexScrubber.scrub(suggestion, patientNameHint).scrubbedText();
        UUID id = audit.recordRequest(ctx.tenantId(), facilityId, ctx.actorId(), modelName,
                sha256(stage1.scrubbedText()), stage1.redactionCount(), sha256(safeSuggestion));
        return new Outcome(id, stage1.scrubbedText(), safeSuggestion, stage1.redactionCount());
    }

    public void recordHumanDecision(TenantContext ctx, UUID auditId, String decision) {
        if (!DECISIONS.contains(decision)) throw new IllegalArgumentException("invalid decision");
        audit.recordHumanDecision(ctx.tenantId(), auditId, decision, ctx.actorId());
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
