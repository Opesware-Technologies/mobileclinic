package com.opeshealth.governance.application;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Port: sign-in and admin events of the identity provider (Keycloak admin API adapter; a fake in tests). Default OFF (opes.audit.keycloak-import.enabled). */
public interface IdentityEventSource {
    /** A login-stream event. {@code id} may be null (older Keycloak versions); {@code details} holds Keycloak's detail map (never stored as such). */
    record LoginEvent(String id, Instant time, String type, String userId, String sessionId, String clientId, String error, Map<String, String> details) {}

    /** An admin-stream event: resource type/path, operation and, when the realm includes representations, the JSON representation. */
    record AdminEvent(String id, Instant time, String operationType, String resourceType, String resourcePath, String representation) {}

    /** Login events with {@code time >= from}, oldest first, at most {@code max}. */
    List<LoginEvent> loginEvents(Instant from, int max);

    /** Admin events with {@code time >= from}, oldest first, at most {@code max}. */
    List<AdminEvent> adminEvents(Instant from, int max);
}
