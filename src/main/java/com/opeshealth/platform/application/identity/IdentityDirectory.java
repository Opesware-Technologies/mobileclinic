package com.opeshealth.platform.application.identity;

import java.util.Optional;
import java.util.Set;

/**
 * Port: the server-side membership of an external subject, read by the authenticator BEFORE a tenant is known
 * (platform.user_memberships, D232 + V1230). The only source of tenant and scope in membership mode.
 */
public interface IdentityDirectory {
    /**
     * @param facilityIds  already filtered to facilities that exist in {@code tenantId} (plus "*")
     * @param tenantStatus control-plane subscription status of the tenant, or null when the tenant has no control-plane record
     */
    record Membership(String tenantId, String status, Set<String> loginRoles, Set<String> facilityIds, String tenantStatus, long version) {
        public Membership {
            loginRoles = loginRoles == null ? Set.of() : Set.copyOf(loginRoles);
            facilityIds = facilityIds == null ? Set.of() : Set.copyOf(facilityIds);
        }
    }

    /** The subject is the identity provider's user id (one provider per deployment: the table holds no issuer). */
    Optional<Membership> resolve(String subject);
}
