package com.opeshealth.platform.application.identity;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port over platform.identity_users / identity_membership_events. Every call runs inside a tenant-bound transaction (RLS isolates). */
public interface IdentityUserRepository {
    record UserRow(String userId, String issuer, String subject, String label, String status, Set<String> loginRoles, Set<String> facilityIds, long version,
            Instant createdAt, String createdBy, Instant updatedAt, String updatedBy) {}

    record MembershipEvent(String eventId, String userId, String action, String status, Set<String> loginRoles, Set<String> facilityIds, long version, String actorId,
            String reason, Instant occurredAt) {}

    /** @return false when the (issuer, subject) pair already exists in ANY tenant. */
    boolean insert(String tenantId, UserRow row);

    Optional<UserRow> find(String userId);

    /** Row lock for a read-modify-write. */
    Optional<UserRow> findForUpdate(String userId);

    List<UserRow> list(String status, String afterUserId, int limit);

    /** Optimistic update: applies only when the stored version equals {@code expectedVersion}; the version becomes expectedVersion + 1. */
    boolean update(String userId, long expectedVersion, String status, Set<String> loginRoles, Set<String> facilityIds, Instant now, String actor);

    void insertEvent(String tenantId, MembershipEvent e);

    /** Newest first; {@code beforeVersion} (exclusive) pages backwards, null = from the newest. */
    List<MembershipEvent> history(String userId, Long beforeVersion, int limit);

    /** Facility ids of the bound tenant (RLS) among {@code ids}. */
    Set<String> existingFacilities(Set<String> ids);
}
