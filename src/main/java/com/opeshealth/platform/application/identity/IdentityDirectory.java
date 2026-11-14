package com.opeshealth.platform.application.identity;

import java.util.Optional;
import java.util.Set;

/** Port: server-side membership of an external subject (platform.identity_users). The only source of tenant and scope in membership mode. */
public interface IdentityDirectory {
    /**
     * @param facilityIds  already filtered to facilities that exist in {@code tenantId} (plus "*")
     * @param tenantStatus control-plane subscription status of the tenant, or null when the tenant has no control-plane record
     */
    record Membership(String tenantId, String userId, String status, Set<String> loginRoles, Set<String> facilityIds, String tenantStatus, long version) {
        public Membership {
            loginRoles = loginRoles == null ? Set.of() : Set.copyOf(loginRoles);
            facilityIds = facilityIds == null ? Set.of() : Set.copyOf(facilityIds);
        }
    }

    Optional<Membership> resolve(String issuer, String subject);
}
