package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;

/**
 * Read-only access to the tenant's outbox for module event consumers (the outbox table belongs to the platform kernel; modules never read it
 * directly). Events are returned in a stable order after the given position so a consumer can keep an offset.
 */
public interface OutboxReader {
    record Event(String eventId, String facilityId, String aggregateType, String aggregateId, String eventType, String payloadJson, Instant occurredAt) {}

    /** Events of {@code eventType} strictly after ({@code afterAt}, {@code afterEventId}) in (occurred_at, event_id) order; null position = from the start. */
    List<Event> after(TenantContext ctx, String eventType, Instant afterAt, String afterEventId, int limit);
}
