package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;
import java.util.Set;

/** Port for modules: is the caller allowed a permission of the catalogue? Default deny. */
public interface PermissionChecker {
    /** Every permission the caller holds: fixed server permissions, compatibility markers, and the tenant's catalogue roles. */
    Set<String> effectivePermissions(TenantContext ctx);

    default boolean has(TenantContext ctx, String permission) { return effectivePermissions(ctx).contains(permission); }

    default boolean hasAny(TenantContext ctx, Set<String> permissions) {
        Set<String> mine = effectivePermissions(ctx);
        return permissions.stream().anyMatch(mine::contains);
    }

    /** @throws RoleException FORBIDDEN when the caller lacks the permission. */
    default void require(TenantContext ctx, String permission) {
        if (!has(ctx, permission)) throw new RoleException(RoleException.Kind.FORBIDDEN, "permission not granted: " + permission);
    }
}
