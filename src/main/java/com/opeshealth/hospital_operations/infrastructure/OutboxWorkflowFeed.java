package com.opeshealth.hospital_operations.infrastructure;

import com.opeshealth.hospital_operations.application.WorkflowFeed;
import com.opeshealth.platform.application.OutboxReader;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** Reads other modules' events through the platform's OutboxReader (never the outbox table directly). Malformed payloads fail loudly. */
public class OutboxWorkflowFeed implements WorkflowFeed {
    private final OutboxReader outbox;
    private final JsonMapper mapper;

    public OutboxWorkflowFeed(OutboxReader outbox, JsonMapper mapper) { this.outbox = outbox; this.mapper = mapper; }

    @Override
    @SuppressWarnings("unchecked")
    public List<FeedEvent> after(TenantContext ctx, String eventType, Instant afterAt, String afterEventId, int limit) {
        List<FeedEvent> out = new ArrayList<>();
        for (OutboxReader.Event e : outbox.after(ctx, eventType, afterAt, afterEventId, limit)) {
            Map<String, Object> payload = mapper.readValue(e.payloadJson(), LinkedHashMap.class);
            out.add(new FeedEvent(e.eventId(), e.facilityId(), e.aggregateId(), e.eventType(), payload, e.occurredAt()));
        }
        return out;
    }
}
