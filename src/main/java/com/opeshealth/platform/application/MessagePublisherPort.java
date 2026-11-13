package com.opeshealth.platform.application;

import java.util.Map;

/** Generic messaging port. Domain code never sees Pub/Sub types. Throws on failure so the relay retries. */
public interface MessagePublisherPort {
    void publish(String eventId, String tenantId, String eventType, String jsonPayload, Map<String, String> attributes);
}
