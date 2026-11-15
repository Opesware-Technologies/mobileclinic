package com.opeshealth.platform.application.identity;

import com.opeshealth.platform.application.PermissionChecker;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.UserMembershipException;
import com.opeshealth.platform.application.UserMembershipException.Kind;
import com.opeshealth.platform.application.identity.LoginRoleRepository.Row;
import com.opeshealth.platform.domain.RoleCatalogueDefaults;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Login roles of a membership (threats M21-M27 of the membership part) and the caller's own identity. Complements UserMembershipService (D232), which
 * owns creation, status and facilities. Default deny: the caller needs the {@code admin} login role. An admin cannot change its own login
 * roles, can only hand out the configured grantable roles, and cannot touch a user whose facility scope exceeds its own. Every change is
 * optimistic-locked on the membership version and appends a membership history event in the same transaction; a no-op writes nothing.
 */
public class LoginRoleService {
    public static final String ADMIN_ROLE = "admin";

    public record View(String subjectId, List<String> roles, long version) {}

    /** Warning shown to staff of a clinic whose subscription is suspended: they keep working, nothing is deleted (owner decision, D242 amended). */
    public static final String WARNING_TENANT_SUSPENDED = "tenant_suspended";

    public record Me(String tenantId, String actorId, List<String> roles, List<String> facilityIds, boolean mfaVerified, List<String> permissions, String tenantStatus,
            List<String> warnings) {}

    private final TenantScopedTransactions tx;
    private final LoginRoleRepository repo;
    private final PermissionChecker permissions;
    private final IdentityPolicy policy;
    private final Clock clock;

    public LoginRoleService(TenantScopedTransactions tx, LoginRoleRepository repo, PermissionChecker permissions, IdentityPolicy policy, Clock clock) {
        this.tx = tx;
        this.repo = repo;
        this.permissions = permissions;
        this.policy = policy;
        this.clock = clock;
    }

    /** Who the server says the caller is: the SPA's source for its tenant, server facility ids (blocker I2) and permissions. Any authenticated caller. */
    public Me me(TenantContext ctx) {
        String tenantStatus = tx.execute(ctx, repo::tenantStatus);
        List<String> warnings = "suspended".equals(tenantStatus) ? List.of(WARNING_TENANT_SUSPENDED) : List.of();
        return new Me(ctx.tenantId(), ctx.actorId(), sorted(ctx.roles()), sorted(ctx.allowedFacilityIds()), ctx.mfaVerified(), sorted(permissions.effectivePermissions(ctx)), tenantStatus,
                warnings);
    }

    public View get(TenantContext ctx, String subjectId) {
        requireAdmin(ctx);
        String subject = subject(subjectId);
        return tx.execute(ctx, () -> view(repo.find(subject, false).orElseThrow(LoginRoleService::notFound)));
    }

    public View set(TenantContext ctx, String subjectId, Set<String> roles, Long expectedVersion, String reason) {
        requireAdmin(ctx);
        String subject = subject(subjectId);
        if (roles == null) throw new UserMembershipException(Kind.INVALID, "roles is required (send the complete new set)");
        if (expectedVersion == null) throw new UserMembershipException(Kind.INVALID, "version is required");
        String why = reason == null || reason.isBlank() ? null : reason.trim();
        if (why == null) throw new UserMembershipException(Kind.INVALID, "reason is required");
        if (why.length() > 500) throw new UserMembershipException(Kind.INVALID, "reason too long");
        if (subject.equals(ctx.actorId())) throw new UserMembershipException(Kind.FORBIDDEN, "you cannot change your own login roles");
        return tx.execute(ctx, () -> {
            Row cur = repo.find(subject, true).orElseThrow(LoginRoleService::notFound);
            // same scope rule as UserMembershipService: the caller must be able to access every facility the user has
            for (String f : cur.facilityIds()) if (!ctx.canAccessFacility(f)) throw new UserMembershipException(Kind.FORBIDDEN, "the user has a facility you cannot access");
            Set<String> want = validated(roles, cur.loginRoles());
            if (cur.version() != expectedVersion) throw new UserMembershipException(Kind.CONFLICT, "stale version");
            if (want.equals(new TreeSet<>(cur.loginRoles()))) return view(cur); // no-op: no version bump, no event
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            if (!repo.update(subject, cur.version(), want, now, ctx.actorId())) throw new UserMembershipException(Kind.CONFLICT, "stale version");
            repo.insertEvent(ctx.tenantId(), subject, String.join(",", want), ctx.actorId(), why, now);
            return new View(subject, List.copyOf(want), cur.version() + 1);
        });
    }

    /**
     * Every requested role must be grantable by a tenant admin, or already be held by the membership (a role set by the platform owner is
     * carried over unchanged); a held role that is not grantable cannot be removed here either.
     */
    private Set<String> validated(Set<String> requested, Set<String> held) {
        Set<String> out = new TreeSet<>();
        for (String r : requested) {
            if (r == null || !(RoleCatalogueDefaults.JWT_ROLES.contains(r) || IdentityPolicy.PLATFORM_ADMIN.equals(r))) throw new UserMembershipException(Kind.INVALID, "unknown role");
            if (!policy.grantableRoles().contains(r) && !held.contains(r)) throw new UserMembershipException(Kind.FORBIDDEN, "this role cannot be granted by a tenant administrator");
            out.add(r);
        }
        for (String h : held)
            if (!policy.grantableRoles().contains(h) && !out.contains(h)) throw new UserMembershipException(Kind.FORBIDDEN, "this membership carries a role only the platform owner can change");
        return out;
    }

    private static View view(Row r) { return new View(r.subjectId(), sorted(r.loginRoles()), r.version()); }

    private static String subject(String s) {
        if (s == null || s.isBlank() || s.trim().length() > 120) throw new UserMembershipException(Kind.INVALID, "subjectId is required");
        return s.trim();
    }

    private static void requireAdmin(TenantContext ctx) {
        if (!ctx.hasRole(ADMIN_ROLE)) throw new UserMembershipException(Kind.FORBIDDEN, "role not permitted");
    }

    private static UserMembershipException notFound() { return new UserMembershipException(Kind.NOT_FOUND, "membership not found"); }

    private static List<String> sorted(Set<String> s) { return new TreeSet<>(s).stream().toList(); }
}
