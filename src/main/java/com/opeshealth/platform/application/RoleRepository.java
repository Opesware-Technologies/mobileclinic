package com.opeshealth.platform.application;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Port (tenant-bound: always called inside a TenantScopedTransactions unit of work). */
public interface RoleRepository {
    record RoleRow(String roleKey, String name, String badge, String description, int sortOrder) {}

    record AssignmentEvent(String eventId, String subjectId, String roleKey, String action, String actorId, String reason, Instant occurredAt) {}

    record PermissionEvent(String eventId, String roleKey, String permissionCode, boolean allowed, String actorId, String reason, Instant occurredAt) {}

    int roleCount(String tenantId);
    void insertRole(String tenantId, RoleRow row, Instant now);
    void insertRolePermission(String tenantId, String roleKey, String code, boolean allowed, Instant now, String by);
    List<RoleRow> roles();
    /** roleKey to (code to allowed), including denied entries. */
    Map<String, Map<String, Boolean>> permissionMatrix();
    /** Row-locks the role's permission rows until the transaction ends, so a concurrent change of the same role waits (If-Match is then checked on committed state). */
    void lockRolePermissions(String roleKey);

    boolean setPermission(String roleKey, String code, boolean allowed, Instant now, String by);
    void insertPermissionEvent(String tenantId, PermissionEvent e);
    void insertAssignmentEvent(String tenantId, AssignmentEvent e);
    /** Roles currently granted to a subject (latest event per role is a grant). */
    Set<String> activeRolesOf(String subjectId);
    List<AssignmentEvent> assignmentHistory(String subjectId, String roleKey, int limit);
    List<PermissionEvent> permissionHistory(String roleKey, int limit);
}
