package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.RoleCatalogueDefaults;
import com.opeshealth.platform.domain.TenantContext;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Compatibility bridge: today every module checks {@code ctx.roles()} against a placeholder set such as {@code Set.of("admin","clinician")}.
 * {@link #requireRole} gives the same answer through the catalogue: a JWT role r yields the marker permission {@code legacy.role.r}
 * (always, from the token, not editable per tenant), and a placeholder set maps to its markers. A module can switch with a one-line change.
 */
public final class LegacyRoleAdapter {
    private LegacyRoleAdapter() {}

    /** The marker permissions the given JWT roles carry. */
    public static Set<String> markersOf(Set<String> jwtRoles) {
        Set<String> out = new LinkedHashSet<>();
        for (String r : jwtRoles) out.add(RoleCatalogueDefaults.legacyPermission(r));
        return out;
    }

    /** The catalogue permissions equivalent to a module's placeholder role set. */
    public static Set<String> permissionsFor(Set<String> placeholderRoles) { return markersOf(placeholderRoles); }

    /** Same truth table as {@code ctx.roles().stream().anyMatch(allowed::contains)}, answered by the catalogue. */
    public static boolean permitted(PermissionChecker checker, TenantContext ctx, Set<String> placeholderRoles) {
        return checker.hasAny(ctx, permissionsFor(placeholderRoles));
    }

    public static void requireRole(PermissionChecker checker, TenantContext ctx, Set<String> placeholderRoles) {
        if (!permitted(checker, ctx, placeholderRoles)) throw new RoleException(RoleException.Kind.FORBIDDEN, "role not permitted");
    }
}
