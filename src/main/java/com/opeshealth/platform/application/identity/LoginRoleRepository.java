package com.opeshealth.platform.application.identity;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/** Port over the login_roles column of platform.user_memberships (V1230). Every call runs inside a tenant-bound transaction (RLS isolates). */
public interface LoginRoleRepository {
    record Row(String subjectId, String status, Set<String> facilityIds, Set<String> loginRoles, long version) {}

    Optional<Row> find(String subjectId, boolean forUpdate);

    /** Control-plane status of the bound tenant, or null when it has no control-plane record. */
    String tenantStatus();

    /** Optimistic update: applies only when the stored version equals {@code expectedVersion}; the version becomes expectedVersion + 1. */
    boolean update(String subjectId, long expectedVersion, Set<String> loginRoles, Instant now, String actor);

    /** Appends a 'set_login_roles' row to the membership history (user_membership_events, append-only). */
    void insertEvent(String tenantId, String subjectId, String detail, String actor, String reason, Instant now);
}
