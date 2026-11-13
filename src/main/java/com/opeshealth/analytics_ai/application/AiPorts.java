package com.opeshealth.analytics_ai.application;

import java.util.UUID;

public final class AiPorts {
    private AiPorts() {}

    /** Outbound model call. Implementations MUST only ever receive scrubbed text. */
    public interface AiModelPort {
        String complete(String model, String scrubbedPrompt);
    }

    public interface AiAuditPort {
        UUID recordRequest(String tenantId, String facilityId, String actorId, String model, String requestHash,
                           int redactionCount, String responseHash);

        void recordHumanDecision(String tenantId, UUID auditId, String decision, String decidedBy);
    }
}
