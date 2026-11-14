package com.opeshealth.platform.application;

/**
 * Port: the plan limits of the CALLING tenant (D360-D369). Runs inside a tenant-bound transaction. A null limit means "not set = unlimited": a limit is enforced
 * only when the owner configured one on the tenant's plan. {@link #NONE} (nothing enforced) is the default for services built without a Spring context.
 */
public interface EntitlementLimits {
    record Limits(Long maxBeds, Long maxActiveStaffUsers, Long maxFacilities) {
        public static final Limits UNLIMITED = new Limits(null, null, null);
    }

    Limits current();

    EntitlementLimits NONE = () -> Limits.UNLIMITED;

    /** Throws when a limit is set and creating one more would exceed it ({@code existing + 1 > limit}). */
    static void requireRoomForOne(String resource, Long limit, long existing) {
        if (limit != null && existing >= limit) throw new EntitlementExceededException(resource, limit, existing);
    }
}
