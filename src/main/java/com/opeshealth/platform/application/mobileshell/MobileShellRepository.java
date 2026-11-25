package com.opeshealth.platform.application.mobileshell;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Persistence port of the mobile app shell (policy acceptance, privacy requests, facility names). Every method filters by tenant AND actor. */
public interface MobileShellRepository {
    record Acceptance(String audience, String version, Instant acceptedAt, String appVersion) {}
    record PrivacyRequest(String id, String actorId, String type, String status, String note, Instant createdAt, Instant updatedAt, long version) {}
    /** publicCode = public facility ID (<TYPE>-<CC>-<CODE>, V60670). */
    record Facility(String facilityId, String name, String publicCode) {}

    Optional<Acceptance> latestAcceptance(String tenantId, String actorId, String audience);
    Optional<Acceptance> findAcceptance(String tenantId, String actorId, String audience, String version);
    void insertAcceptance(String tenantId, String actorId, Acceptance a);

    Optional<PrivacyRequest> findRequest(String tenantId, String actorId, String requestId);
    Optional<PrivacyRequest> openRequest(String tenantId, String actorId, String type);
    void insertRequest(String tenantId, PrivacyRequest r);
    List<PrivacyRequest> listRequests(String tenantId, String actorId);

    /** Facilities of the tenant; ids null = all of them. */
    List<Facility> facilities(String tenantId, List<String> ids);
}
