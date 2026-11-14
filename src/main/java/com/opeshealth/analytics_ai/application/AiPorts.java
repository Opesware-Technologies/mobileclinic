package com.opeshealth.analytics_ai.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class AiPorts {
    private AiPorts() {}

    /** One AI request and its human decision. Hashes only: neither raw nor scrubbed text is ever stored. */
    public record AiDecisionRow(UUID auditId, String facilityId, String actorId, String model, String requestHash, int redactionCount, String responseHash, String humanDecision,
                                String decidedBy, Instant decidedAt, Instant createdAt) {}

    /** Outbound model call. Implementations MUST only ever receive scrubbed text. */
    public interface AiModelPort {
        String complete(String model, String scrubbedPrompt);
    }

    public interface AiAuditPort {
        UUID recordRequest(String tenantId, String facilityId, String actorId, String model, String requestHash,
                           int redactionCount, String responseHash);

        void recordHumanDecision(String tenantId, UUID auditId, String decision, String decidedBy);

        Optional<AiDecisionRow> find(String tenantId, UUID auditId);

        /** Newest first; {@code before} is the createdAt of the last row of the previous page (null = first page). */
        List<AiDecisionRow> list(String tenantId, String humanDecision, Instant before, java.util.UUID beforeId, int limit);
    }
}
