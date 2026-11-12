package com.opeshealth.mobileclinic.kernel;

import java.time.Instant;
import java.util.UUID;

/**
 * Shared Kernel Domain Event (Part 7.0 & 7.1)
 * All 15 bounded contexts communicate via immutable domain events published to the Transactional Outbox.
 */
public record DomainEvent(
    String eventId,
    String eventType,
    String domainCode,
    String aggregateType,
    String aggregateId,
    String tenantId,
    String actorName,
    String payloadJson,
    String occurredAt
) {
    public static DomainEvent create(
        String eventType,
        String domainCode,
        String aggregateType,
        String aggregateId,
        String tenantId,
        String actorName,
        String payloadJson
    ) {
        return new DomainEvent(
            "evt-" + UUID.randomUUID().toString().substring(0, 8),
            eventType,
            domainCode,
            aggregateType,
            aggregateId,
            tenantId != null ? tenantId : "th-hgy-001",
            actorName != null ? actorName : "Dr. Kwame Mensah, MD",
            payloadJson,
            Instant.now().toString()
        );
    }
}
