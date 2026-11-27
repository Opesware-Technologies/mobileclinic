package com.opeshealth.platform.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port (tenant-bound: always called inside a TenantScopedTransactions unit of work). */
public interface UserMembershipRepository {
    record Membership(String subjectId, String displayName, String status, List<String> facilityIds, long version, Instant createdAt, String createdBy, Instant updatedAt, String updatedBy) {}

    record Event(String eventId, String subjectId, String action, String detail, String actorId, String reason, Instant occurredAt) {}

    /** @return false when the subject already belongs to some tenant (the unique index spans tenants). */
    boolean insert(String tenantId, Membership m);
    Optional<Membership> find(String subjectId, boolean forUpdate);
    List<Membership> list(int limit);
    /** Active memberships of the bound tenant (plan limit check, D360-D369). */
    long countActive();
    boolean update(Membership before, String displayName, String status, List<String> facilityIds, Instant now, String by);
    void insertEvent(String tenantId, Event e);
    List<Event> history(String subjectId, int limit);

    /** The ids among {@code ids} that are facilities of the bound tenant (platform.facilities, RLS). */
    java.util.Set<String> existingFacilities(List<String> ids);

    /** The display name of the first of {@code ids} that is a facility of the bound tenant, or of its first facility for "*" (welcome e-mail). */
    default Optional<String> facilityDisplayName(List<String> ids) { return Optional.empty(); }
}
