package com.opeshealth.platform.domain;

import java.util.Set;

/**
 * Verified identity scope of the current request. Built only from a verified token
 * (never from client-controlled headers outside the demo profile). Pure domain type.
 *
 * @param tenantId           customer organisation; enforced by PostgreSQL RLS
 * @param allowedFacilityIds sites the actor may access; {@code "*"} = whole tenant.
 *                           Enforced in the application layer, not by RLS.
 */
public record TenantContext(
        String tenantId,
        Set<String> allowedFacilityIds,
        String actorId,
        Set<String> roles,
        boolean mfaVerified) {

    public static final String ALL_FACILITIES = "*";

    public TenantContext {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException("tenantId is required");
        }
        if (actorId == null || actorId.isBlank()) {
            throw new IllegalArgumentException("actorId is required");
        }
        allowedFacilityIds = allowedFacilityIds == null ? Set.of() : Set.copyOf(allowedFacilityIds);
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }

    /** Organisation-wide records (facilityId == null) are visible to every actor of the tenant. */
    public boolean canAccessFacility(String facilityId) {
        if (facilityId == null) {
            return true;
        }
        return allowedFacilityIds.contains(ALL_FACILITIES) || allowedFacilityIds.contains(facilityId);
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }
}
