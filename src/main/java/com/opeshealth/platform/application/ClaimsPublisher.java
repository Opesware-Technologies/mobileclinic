package com.opeshealth.platform.application;

import java.util.List;

/**
 * Port: pushes a user's claim set into the identity provider (Firebase custom claims via the Admin SDK). The default adapter publishes NOTHING
 * and says so; a real adapter needs live credentials and is an owner step (docs/IDENTITY_BRIDGE_DECISION.md). Claims are derived on the server only.
 */
public interface ClaimsPublisher {
    record ClaimSet(String subjectId, String tenantId, List<String> allowedFacilityIds, List<String> roles, boolean enabled) {}

    record Result(boolean published, String detail) {}

    Result publish(ClaimSet claims);
}
