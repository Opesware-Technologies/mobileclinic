package com.opeshealth.platform.application.identity;

import com.opeshealth.platform.domain.RoleCatalogueDefaults;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Configurable placeholders of the bridge (owner decisions, docs/IDENTITY_BRIDGE_DECISION.md).
 *
 * @param blockedTenantStatuses control-plane statuses whose users are refused (default: deprovisioned only)
 * @param platformAdminTenantId the only tenant whose identities may carry platform_admin; null = nobody (blocker I6)
 * @param grantableRoles        login roles a tenant admin may hand out through the membership endpoints
 */
public record IdentityPolicy(Set<String> blockedTenantStatuses, String platformAdminTenantId, Set<String> grantableRoles) {
    public static final String PLATFORM_ADMIN = "platform_admin";
    public static final Set<String> DEFAULT_BLOCKED = Set.of("deprovisioned");
    public static final Set<String> DEFAULT_GRANTABLE = Set.of("admin", "clinician");
    private static final Set<String> STAFF = Set.of("saas_admin", "research_officer", "admin", "clinician", PLATFORM_ADMIN);

    public IdentityPolicy {
        blockedTenantStatuses = blockedTenantStatuses == null || blockedTenantStatuses.isEmpty() ? DEFAULT_BLOCKED : Set.copyOf(blockedTenantStatuses);
        if (!blockedTenantStatuses.contains("deprovisioned")) throw new IllegalArgumentException("deprovisioned tenants must always be blocked");
        platformAdminTenantId = platformAdminTenantId == null || platformAdminTenantId.isBlank() ? null : platformAdminTenantId.trim();
        grantableRoles = grantableRoles == null || grantableRoles.isEmpty() ? DEFAULT_GRANTABLE : Set.copyOf(grantableRoles);
        for (String r : grantableRoles)
            if (!RoleCatalogueDefaults.JWT_ROLES.contains(r) || r.equals("saas_admin"))
                throw new IllegalArgumentException("role cannot be made grantable by a tenant admin: " + r);
    }

    public static IdentityPolicy defaults() { return new IdentityPolicy(null, null, null); }

    /** Known login roles only; platform_admin survives only inside the configured platform tenant. Unknown roles are dropped. */
    public Set<String> effectiveRoles(String tenantId, Iterable<String> claimed) {
        Set<String> out = new LinkedHashSet<>();
        for (String r : claimed) {
            if (RoleCatalogueDefaults.JWT_ROLES.contains(r)) out.add(r);
            else if (PLATFORM_ADMIN.equals(r) && platformAdminTenantId != null && platformAdminTenantId.equals(tenantId)) out.add(r);
        }
        return out;
    }

    public static boolean anyStaff(Set<String> roles) { return roles.stream().anyMatch(STAFF::contains); }
}
