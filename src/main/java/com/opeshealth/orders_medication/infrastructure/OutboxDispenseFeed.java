package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.DispenseFeed;
import com.opeshealth.platform.application.OutboxReader;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads {@code outpatient_clinical.encounter.recorded} through the platform's OutboxReader (never the outbox table directly). Malformed payloads fail loudly. */
public class OutboxDispenseFeed implements DispenseFeed {
    public static final String EVENT_TYPE = "outpatient_clinical.encounter.recorded";
    private final OutboxReader outbox;
    private final JsonMapper mapper;

    public OutboxDispenseFeed(OutboxReader outbox, JsonMapper mapper) { this.outbox = outbox; this.mapper = mapper; }

    @Override
    public List<DispenseEvent> after(TenantContext ctx, Instant afterAt, String afterEventId, int limit) {
        List<DispenseEvent> out = new ArrayList<>();
        for (OutboxReader.Event e : outbox.after(ctx, EVENT_TYPE, afterAt, afterEventId, limit)) {
            JsonNode n = mapper.readTree(e.payloadJson());
            List<Item> items = new ArrayList<>();
            for (JsonNode p : n.path("prescriptions")) items.add(new Item(p.path("medicationId").asString(), p.path("quantity").asInt()));
            out.add(new DispenseEvent(e.eventId(), e.facilityId(), n.path("encounterId").asString(e.aggregateId()), e.occurredAt(), items));
        }
        return out;
    }
}
