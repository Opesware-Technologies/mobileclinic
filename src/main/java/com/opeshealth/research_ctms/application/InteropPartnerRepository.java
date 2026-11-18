package com.opeshealth.research_ctms.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port for the clinic-entered partner endpoint registry (Module 86). Registry rows are reference data only. */
public interface InteropPartnerRepository {
    record Partner(long id, String name, String protocol, String baseUrl, boolean active, int version, String createdBy, Instant createdAt, Instant updatedAt) {}

    Partner insert(String tenantId, String name, String protocol, String baseUrl, boolean active, String actor);

    List<Partner> list(String tenantId, long afterId, int limit);

    Optional<Partner> find(String tenantId, long id);

    /** Optimistic update; a null protocol keeps the stored one; empty when the expected version no longer matches. */
    Optional<Partner> update(String tenantId, long id, int expectedVersion, String name, String protocol, String baseUrl, boolean active);
}
