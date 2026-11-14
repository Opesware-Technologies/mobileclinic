package com.opeshealth.hospital_operations.application;

import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Port: other modules' outbox events of one type, with the flat JSON payload parsed (the adapter reads them through the platform's OutboxReader, never a table). */
public interface WorkflowFeed {
    record FeedEvent(String eventId, String facilityId, String aggregateId, String type, Map<String, Object> payload, Instant occurredAt) {
        public String str(String key) { Object o = payload.get(key); return o == null ? null : o.toString(); }
    }

    List<FeedEvent> after(TenantContext ctx, String eventType, Instant afterAt, String afterEventId, int limit);
}
