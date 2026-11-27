package com.opeshealth.platform.application.identity;

import com.opeshealth.platform.domain.RoleCatalogueDefaults;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Configurable placeholders of the bridge (owner decisions, docs/IDENTITY_BRIDGE_DECISION.md).
 *
 * @param blockedTenantStatuses control-plane statuses whose users are refused (default: deprovisioned only)
 * @param platformAdminTenantId the platform operator's tenant; restricts platform_admin to it (membership: null = nobody; signed claims: null = unrestricted, D200)
 * @param grantableRoles        login roles a tenant admin may hand out through the membership endpoints
 * @param acceptSuspendedOfflineSync whether a SUSPENDED user may still push queued offline work (sync push only, nothing else)
 */
public record IdentityPolicy(Set<String> blockedTenantStatuses, String platformAdminTenantId, Set<String> grantableRoles, boolean acceptSuspendedOfflineSync) {
    /** Owner decision of 2026-11-14 (D247 amended): the queued offline work of a suspended user is accepted at sync push. */
    public IdentityPolicy(Set<String> blockedTenantStatuses, String platformAdminTenantId, Set<String> grantableRoles) {
        this(blockedTenantStatuses, platformAdminTenantId, grantableRoles, true);
    }

    public static final String PLATFORM_ADMIN = "platform_admin";
    public static final Set<String> DEFAULT_BLOCKED = Set.of("deprovisioned");
    public static final Set<String> DEFAULT_GRANTABLE = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "hr_payroll", "accountant", "pharmacy_assistant", "auditor");   // feat/workspaces D6: + pharmacy_assistant; feat/audit-trail: + auditor (read-only audit); D760: + the five desk roles
    /** Same staff set as KeycloakJwtConverter: platform_admin carries no MFA flag until its MFA policy is decided (D200, I6). */
    private static final Set<String> STAFF = Set.of("saas_admin", "research_officer", "admin", "clinician",
            "triage_nurse", "ward_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "hr_payroll", "accountant", "pharmacy_assistant", "auditor");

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

    /**
     * Roles read from SIGNED claims (Keycloak). Same set as KeycloakJwtConverter.KNOWN_ROLES (D200: platform_admin is a realm role); unknown
     * roles are dropped. Optional hardening: when a platform tenant is configured, platform_admin survives only inside that tenant.
     */
    public Set<String> signedRoles(String tenantId, Iterable<String> claimed) {
        Set<String> out = new LinkedHashSet<>();
        for (String r : claimed) {
            if (RoleCatalogueDefaults.JWT_ROLES.contains(r)) out.add(r);
            else if (PLATFORM_ADMIN.equals(r) && (platformAdminTenantId == null || platformAdminTenantId.equals(tenantId))) out.add(r);
        }
        return out;
    }

    /**
     * Roles read from the MEMBERSHIP table. Stricter: clinic users live in the same table, so platform_admin is honoured only when the owner
     * has named the platform tenant AND the membership belongs to it; unset = nobody.
     */
    public Set<String> membershipRoles(String tenantId, Iterable<String> stored) {
        Set<String> out = new LinkedHashSet<>();
        for (String r : stored) {
            if (RoleCatalogueDefaults.JWT_ROLES.contains(r)) out.add(r);
            else if (PLATFORM_ADMIN.equals(r) && platformAdminTenantId != null && platformAdminTenantId.equals(tenantId)) out.add(r);
        }
        return out;
    }

    public static boolean anyStaff(Set<String> roles) { return roles.stream().anyMatch(STAFF::contains); }
}
