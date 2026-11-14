package com.opeshealth.platform.application.identity;

import com.opeshealth.platform.application.PermissionChecker;
import com.opeshealth.platform.application.RoleCatalogueService;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.identity.IdentityAdminException.Kind;
import com.opeshealth.platform.application.identity.IdentityUserRepository.MembershipEvent;
import com.opeshealth.platform.application.identity.IdentityUserRepository.UserRow;
import com.opeshealth.platform.domain.RoleCatalogueDefaults;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Admin-only management of the membership table (threats T21-T27). Default deny: the caller needs the {@code admin} login role.
 * An admin cannot change its own membership, can only hand out the configured grantable login roles and only facilities it can
 * access itself, and cannot touch a user whose scope exceeds its own. The issuer is the deployment's configured issuer, never a
 * request field. Every change bumps the version, is optimistic-locked and writes an append-only event in the same transaction.
 */
public class IdentityAdminService {
    public static final String ADMIN_ROLE = "admin";
    public static final Set<String> STATUSES = Set.of("active", "suspended", "disabled");
    private static final Pattern SUBJECT = Pattern.compile("[A-Za-z0-9_.:@|-]{1,128}");
    private static final Pattern FACILITY = Pattern.compile("[A-Za-z0-9_.:-]{1,64}");

    public record UserView(String userId, String subject, String label, String status, List<String> roles, List<String> facilityIds, List<String> catalogueRoles, long version,
            Instant createdAt, String createdBy, Instant updatedAt, String updatedBy) {}

    public record Page(List<UserView> items, String nextCursor) {}

    public record HistoryPage(List<MembershipEvent> items, String nextCursor) {}

    public record Me(String tenantId, String actorId, List<String> roles, List<String> facilityIds, boolean mfaVerified, List<String> permissions) {}

    public record NewUser(String subject, String label, Set<String> roles, Set<String> facilityIds, String reason) {}

    private final TenantScopedTransactions tx;
    private final IdentityUserRepository repo;
    private final RoleCatalogueService catalogue;
    private final PermissionChecker permissions;
    private final IdentityPolicy policy;
    private final String issuer;
    private final Clock clock;

    /** @param issuer the issuer new memberships are bound to (the configured identity provider of this deployment); null = creation refused */
    public IdentityAdminService(TenantScopedTransactions tx, IdentityUserRepository repo, RoleCatalogueService catalogue, PermissionChecker permissions, IdentityPolicy policy,
            String issuer, Clock clock) {
        this.tx = tx;
        this.repo = repo;
        this.catalogue = catalogue;
        this.permissions = permissions;
        this.policy = policy;
        this.issuer = issuer == null || issuer.isBlank() ? null : issuer.trim();
        this.clock = clock;
    }

    /** Who the server says the caller is: the SPA's source for its tenant, facility ids (blocker I2) and permissions. Any authenticated caller. */
    public Me me(TenantContext ctx) {
        return new Me(ctx.tenantId(), ctx.actorId(), sorted(ctx.roles()), sorted(ctx.allowedFacilityIds()), ctx.mfaVerified(), sorted(permissions.effectivePermissions(ctx)));
    }

    public Page list(TenantContext ctx, String status, String cursor, int limit) {
        requireAdmin(ctx);
        if (status != null && !STATUSES.contains(status)) throw new IdentityAdminException(Kind.INVALID, "unknown status");
        if (cursor != null && !isUuid(cursor)) throw new IdentityAdminException(Kind.INVALID, "invalid cursor");
        int n = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> {
            List<UserRow> rows = repo.list(status, cursor, n + 1);
            boolean more = rows.size() > n;
            List<UserView> items = rows.stream().limit(n).map(r -> view(ctx, r)).toList();
            return new Page(items, more ? items.get(items.size() - 1).userId() : null);
        });
    }

    public UserView get(TenantContext ctx, String userId) {
        requireAdmin(ctx);
        return tx.execute(ctx, () -> view(ctx, repo.find(userId).orElseThrow(IdentityAdminService::notFound)));
    }

    /** Append-only history, newest first; the cursor is the version of the last item of the previous page. */
    public HistoryPage history(TenantContext ctx, String userId, String cursor, int limit) {
        requireAdmin(ctx);
        Long before = null;
        if (cursor != null) {
            if (!cursor.matches("[0-9]{1,18}")) throw new IdentityAdminException(Kind.INVALID, "invalid cursor");
            before = Long.parseLong(cursor);
        }
        int n = Math.max(1, Math.min(limit, 200));
        Long from = before;
        return tx.execute(ctx, () -> {
            repo.find(userId).orElseThrow(IdentityAdminService::notFound);
            List<MembershipEvent> rows = repo.history(userId, from, n + 1);
            List<MembershipEvent> items = rows.stream().limit(n).toList();
            return new HistoryPage(items, rows.size() > n ? Long.toString(items.get(items.size() - 1).version()) : null);
        });
    }

    public UserView create(TenantContext ctx, NewUser in) {
        requireAdmin(ctx);
        if (issuer == null) throw new IdentityAdminException(Kind.CONFLICT, "no identity issuer is configured for this deployment");
        if (in == null || in.subject() == null || !SUBJECT.matcher(in.subject()).matches()) throw new IdentityAdminException(Kind.INVALID, "subject is required (the identity provider's user id)");
        if (in.subject().equals(ctx.actorId())) throw new IdentityAdminException(Kind.FORBIDDEN, "an administrator cannot create or change its own membership");
        String label = text(in.label(), 160, "label");
        String reason = text(in.reason(), 500, "reason");
        Set<String> roles = roles(in.roles(), Set.of());
        return tx.execute(ctx, () -> {
            Set<String> facilities = facilities(ctx, in.facilityIds());
            Instant now = now();
            UserRow row = new UserRow(UUID.randomUUID().toString(), issuer, in.subject(), label, "active", roles, facilities, 1, now, ctx.actorId(), now, ctx.actorId());
            // Generic on purpose: the subject may exist in ANOTHER tenant and the answer must not say where (threat T25).
            if (!repo.insert(ctx.tenantId(), row)) throw new IdentityAdminException(Kind.CONFLICT, "this subject is already registered");
            repo.insertEvent(ctx.tenantId(), event(row, "created", ctx, reason, now));
            return view(ctx, row);
        });
    }

    public UserView setStatus(TenantContext ctx, String userId, String status, Long expectedVersion, String reason) {
        requireAdmin(ctx);
        if (status == null || !STATUSES.contains(status)) throw new IdentityAdminException(Kind.INVALID, "status must be active, suspended or disabled");
        return change(ctx, userId, expectedVersion, reason, "status_changed", cur -> new UserRow(cur.userId(), cur.issuer(), cur.subject(), cur.label(), status, cur.loginRoles(),
                cur.facilityIds(), cur.version(), cur.createdAt(), cur.createdBy(), cur.updatedAt(), cur.updatedBy()));
    }

    public UserView setAccess(TenantContext ctx, String userId, Set<String> roles, Set<String> facilityIds, Long expectedVersion, String reason) {
        requireAdmin(ctx);
        if (roles == null || facilityIds == null) throw new IdentityAdminException(Kind.INVALID, "roles and facilityIds are required (send the complete new sets)");
        return change(ctx, userId, expectedVersion, reason, "access_changed", cur -> new UserRow(cur.userId(), cur.issuer(), cur.subject(), cur.label(), cur.status(),
                roles(roles, cur.loginRoles()), facilities(ctx, facilityIds), cur.version(), cur.createdAt(), cur.createdBy(), cur.updatedAt(), cur.updatedBy()));
    }

    // ---- internals ---------------------------------------------------------------------------------------------------------------------

    private UserView change(TenantContext ctx, String userId, Long expectedVersion, String reason, String action, java.util.function.UnaryOperator<UserRow> next) {
        if (expectedVersion == null) throw new IdentityAdminException(Kind.INVALID, "version is required");
        String why = text(reason, 500, "reason");
        if (why == null) throw new IdentityAdminException(Kind.INVALID, "reason is required");
        return tx.execute(ctx, () -> {
            UserRow cur = repo.findForUpdate(userId).orElseThrow(IdentityAdminService::notFound);
            if (cur.subject().equals(ctx.actorId())) throw new IdentityAdminException(Kind.FORBIDDEN, "an administrator cannot create or change its own membership");
            requireWithinScope(ctx, cur.facilityIds());
            if (cur.version() != expectedVersion) throw new IdentityAdminException(Kind.CONFLICT, "the membership was changed by someone else; reload and retry");
            UserRow want = next.apply(cur);
            if (want.status().equals(cur.status()) && want.loginRoles().equals(cur.loginRoles()) && want.facilityIds().equals(cur.facilityIds())) return view(ctx, cur); // no-op: no event
            Instant now = now();
            if (!repo.update(userId, cur.version(), want.status(), want.loginRoles(), want.facilityIds(), now, ctx.actorId()))
                throw new IdentityAdminException(Kind.CONFLICT, "the membership was changed by someone else; reload and retry");
            UserRow saved = new UserRow(cur.userId(), cur.issuer(), cur.subject(), cur.label(), want.status(), want.loginRoles(), want.facilityIds(), cur.version() + 1,
                    cur.createdAt(), cur.createdBy(), now, ctx.actorId());
            repo.insertEvent(ctx.tenantId(), event(saved, action, ctx, why, now));
            return view(ctx, saved);
        });
    }

    /**
     * Every requested role must be grantable by a tenant admin, or already be held by the membership (a role set by the platform owner is
     * carried over unchanged); a held role that is not grantable cannot be removed here either.
     */
    private Set<String> roles(Set<String> requested, Set<String> held) {
        Set<String> out = new TreeSet<>();
        if (requested != null) for (String r : requested) {
            if (r == null || !(RoleCatalogueDefaults.JWT_ROLES.contains(r) || IdentityPolicy.PLATFORM_ADMIN.equals(r))) throw new IdentityAdminException(Kind.INVALID, "unknown role");
            if (!policy.grantableRoles().contains(r) && !held.contains(r)) throw new IdentityAdminException(Kind.FORBIDDEN, "this role cannot be granted by a tenant administrator");
            out.add(r);
        }
        for (String h : held)
            if (!policy.grantableRoles().contains(h) && !out.contains(h)) throw new IdentityAdminException(Kind.FORBIDDEN, "this membership carries a role only the platform owner can change");
        return out;
    }

    /** Facility ids must exist in the caller's tenant (RLS) and lie inside the caller's own scope; "*" needs "*". Runs inside the transaction. */
    private Set<String> facilities(TenantContext ctx, Set<String> requested) {
        Set<String> ids = new TreeSet<>();
        if (requested != null) for (String f : requested) {
            if (f == null || !(f.equals(TenantContext.ALL_FACILITIES) || FACILITY.matcher(f).matches())) throw new IdentityAdminException(Kind.INVALID, "invalid facility id");
            ids.add(f);
        }
        requireWithinScope(ctx, ids);
        Set<String> real = new TreeSet<>(ids);
        real.remove(TenantContext.ALL_FACILITIES);
        if (!repo.existingFacilities(real).containsAll(real)) throw new IdentityAdminException(Kind.INVALID, "unknown facility id");
        return ids;
    }

    private static void requireWithinScope(TenantContext ctx, Set<String> facilityIds) {
        if (ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES)) return;
        for (String f : facilityIds)
            if (f.equals(TenantContext.ALL_FACILITIES) || !ctx.allowedFacilityIds().contains(f))
                throw new IdentityAdminException(Kind.FORBIDDEN, "facility scope exceeds your own");
    }

    private UserView view(TenantContext ctx, UserRow r) {
        return new UserView(r.userId(), r.subject(), r.label(), r.status(), sorted(r.loginRoles()), sorted(r.facilityIds()), sorted(catalogue.activeAssignments(ctx, r.subject())),
                r.version(), r.createdAt(), r.createdBy(), r.updatedAt(), r.updatedBy());
    }

    private static MembershipEvent event(UserRow r, String action, TenantContext ctx, String reason, Instant now) {
        return new MembershipEvent(UUID.randomUUID().toString(), r.userId(), action, r.status(), r.loginRoles(), r.facilityIds(), r.version(), ctx.actorId(), reason, now);
    }

    private static void requireAdmin(TenantContext ctx) {
        if (!ctx.hasRole(ADMIN_ROLE)) throw new IdentityAdminException(Kind.FORBIDDEN, "role not permitted");
    }

    private static IdentityAdminException notFound() { return new IdentityAdminException(Kind.NOT_FOUND, "unknown user"); }

    private static String text(String s, int max, String field) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        if (t.length() > max) throw new IdentityAdminException(Kind.INVALID, field + " too long");
        return t;
    }

    private static boolean isUuid(String s) {
        try {
            return UUID.fromString(s).toString().equalsIgnoreCase(s);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static List<String> sorted(Set<String> s) { return new TreeSet<>(s).stream().toList(); }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
}
