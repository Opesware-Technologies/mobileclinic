package com.opeshealth.control_plane.application;

import java.util.List;

/** Port over the SECURITY DEFINER flag functions of V1072. Must run in a transaction that {@link ControlPlaneRepository#bindActor} marked with the verified actor. */
public interface TenantFlagRepository {
    record Flag(String module, boolean enabled, boolean explicit) {}

    /** found=false: no such tenant. before/after are the state around the change (explicit=false means no row, i.e. OFF by default). */
    record Change(boolean found, Flag before, Flag after) {}

    /** Empty when the tenant does not exist. */
    List<Flag> flags(String tenantId);

    /** @param enabled null clears the flag. */
    Change set(String tenantId, String module, Boolean enabled);
}
