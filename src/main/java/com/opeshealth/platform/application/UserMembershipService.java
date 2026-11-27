package com.opeshealth.platform.application;

import com.opeshealth.platform.application.UserMembershipException.Kind;
import com.opeshealth.platform.application.UserMembershipRepository.Event;
import com.opeshealth.platform.application.UserMembershipRepository.Membership;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Authoritative user to tenant/facility/status membership (D232). Admin only. A caller can only give a user facilities it can itself access, so
 * a facility admin cannot widen scope beyond its own. The claim set is computed here and handed to the {@link ClaimsPublisher} port; a suspended
 * membership publishes an empty, disabled claim set. Never deletes; every change is an append-only event.
 */
public class UserMembershipService {
    public static final String ADMIN_ROLE = "admin";

    private final TenantScopedTransactions tx;
    private final UserMembershipRepository repo;
    private final RoleRepository roles;
    private final ClaimsPublisher publisher;
    private final Clock clock;

    /** Plan limits (D360-D369); NONE unless wired. Only a configured max-active-staff-users is enforced (create and reactivate). */
    private EntitlementLimits entitlements = EntitlementLimits.NONE;

    public UserMembershipService withEntitlements(EntitlementLimits entitlements) {
        this.entitlements = java.util.Objects.requireNonNull(entitlements, "entitlements");
        return this;
    }

    /** Welcome e-mail of a membership created with an e-mail address (docs/EMAILS.md); NONE unless wired. Sent after the commit, never fails it. */
    private com.opeshealth.platform.application.mail.WelcomeMailer welcomeMailer = com.opeshealth.platform.application.mail.WelcomeMailer.NONE;

    public UserMembershipService withWelcomeMailer(com.opeshealth.platform.application.mail.WelcomeMailer mailer) {
        this.welcomeMailer = mailer == null ? com.opeshealth.platform.application.mail.WelcomeMailer.NONE : mailer;
        return this;
    }

    private static final java.util.regex.Pattern EMAIL = java.util.regex.Pattern.compile(
            "^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]{1,64}@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$");

    public UserMembershipService(TenantScopedTransactions tx, UserMembershipRepository repo, RoleRepository roles, ClaimsPublisher publisher, Clock clock) {
        this.tx = tx;
        this.repo = repo;
        this.roles = roles;
        this.publisher = publisher;
        this.clock = clock;
    }

    public Membership create(TenantContext ctx, String subjectId, String displayName, List<String> facilityIds, String reason) {
        return create(ctx, subjectId, displayName, facilityIds, reason, null);
    }

    /** @param email optional: when given (and valid), the new staff member gets the welcome e-mail after the commit (no password, no token). Not stored. */
    public Membership create(TenantContext ctx, String subjectId, String displayName, List<String> facilityIds, String reason, String email) {
        requireAdmin(ctx);
        String subject = subject(subjectId);
        List<String> facilities = facilities(ctx, facilityIds);
        String address = blank(email);
        if (address != null && (address.length() > 254 || !EMAIL.matcher(address).matches())) throw new UserMembershipException(Kind.INVALID, "email is not a valid e-mail address");
        String[] facilityName = new String[1];
        Membership created = tx.execute(ctx, () -> {
            requireExisting(facilities);
            requireStaffRoom();
            Instant now = now();
            Membership m = new Membership(subject, blank(displayName), "active", facilities, 1, now, ctx.actorId(), now, ctx.actorId());
            if (!repo.insert(ctx.tenantId(), m)) throw new UserMembershipException(Kind.CONFLICT, "this identity is already provisioned");
            repo.insertEvent(ctx.tenantId(), event(subject, "create", String.join(",", facilities), ctx, reason, now));
            if (address != null) {
                try { facilityName[0] = repo.facilityDisplayName(facilities).orElse(null); } catch (RuntimeException e) { facilityName[0] = null; }
            }
            return m;
        });
        // committed: welcome the new staff member (asynchronous; a mail problem never fails the account creation)
        if (address != null) com.opeshealth.platform.application.mail.WelcomeMailer.safely(welcomeMailer, new com.opeshealth.platform.application.mail.WelcomeMailer.Welcome(com.opeshealth.platform.application.mail.WelcomeMailer.STAFF, address, created.displayName(), facilityName[0], null, "en", ctx.tenantId() + "/" + subject));
        return created;
    }

    public Membership get(TenantContext ctx, String subjectId) {
        requireAdmin(ctx);
        return tx.execute(ctx, () -> repo.find(subject(subjectId), false).orElseThrow(this::notFound));
    }

    public List<Membership> list(TenantContext ctx, int limit) {
        requireAdmin(ctx);
        return tx.execute(ctx, () -> repo.list(bounded(limit)));
    }

    public List<Event> history(TenantContext ctx, String subjectId, int limit) {
        requireAdmin(ctx);
        return tx.execute(ctx, () -> repo.history(subject(subjectId), bounded(limit)));
    }

    public Membership suspend(TenantContext ctx, String subjectId, long version, String reason) { return setStatus(ctx, subjectId, version, "suspended", "suspend", reason); }

    public Membership reactivate(TenantContext ctx, String subjectId, long version, String reason) { return setStatus(ctx, subjectId, version, "active", "reactivate", reason); }

    public Membership setFacilities(TenantContext ctx, String subjectId, long version, List<String> facilityIds, String reason) {
        requireAdmin(ctx);
        String subject = subject(subjectId);
        List<String> facilities = facilities(ctx, facilityIds);
        return tx.execute(ctx, () -> {
            requireExisting(facilities);
            Membership m = repo.find(subject, true).orElseThrow(this::notFound);
            // the caller must be able to manage every facility the user currently has, otherwise it could strip a scope it does not hold
            for (String f : m.facilityIds()) if (!ctx.canAccessFacility(f)) throw new UserMembershipException(Kind.FORBIDDEN, "the user has a facility you cannot access");
            return apply(ctx, m, version, m.displayName(), m.status(), facilities, "set_facilities", String.join(",", facilities), reason);
        });
    }

    private Membership setStatus(TenantContext ctx, String subjectId, long version, String status, String action, String reason) {
        requireAdmin(ctx);
        String subject = subject(subjectId);
        return tx.execute(ctx, () -> {
            Membership m = repo.find(subject, true).orElseThrow(this::notFound);
            if (m.subjectId().equals(ctx.actorId())) throw new UserMembershipException(Kind.FORBIDDEN, "you cannot change your own membership status");
            if (status.equals("active") && !m.status().equals("active")) requireStaffRoom();
            for (String f : m.facilityIds()) if (!ctx.canAccessFacility(f)) throw new UserMembershipException(Kind.FORBIDDEN, "the user has a facility you cannot access");
            return apply(ctx, m, version, m.displayName(), status, m.facilityIds(), action, status, reason);
        });
    }

    private Membership apply(TenantContext ctx, Membership m, long version, String name, String status, List<String> facilities, String action, String detail, String reason) {
        if (m.version() != version) throw new UserMembershipException(Kind.CONFLICT, "stale version");
        Instant now = now();
        if (!repo.update(m, name, status, facilities, now, ctx.actorId())) throw new UserMembershipException(Kind.CONFLICT, "stale version");
        repo.insertEvent(ctx.tenantId(), event(m.subjectId(), action, detail, ctx, reason, now));
        return repo.find(m.subjectId(), false).orElseThrow(this::notFound);
    }

    /** The claim set that SHOULD be in the user's token: derived from the membership and the active role assignments only. */
    public ClaimsPublisher.ClaimSet claimsFor(TenantContext ctx, String subjectId) {
        requireAdmin(ctx);
        return tx.execute(ctx, () -> claims(ctx, repo.find(subject(subjectId), false).orElseThrow(this::notFound)));
    }

    /** Hands the claim set to the publisher port and records that it was attempted. The default port publishes nothing. */
    public ClaimsPublisher.Result publishClaims(TenantContext ctx, String subjectId, String reason) {
        requireAdmin(ctx);
        String subject = subject(subjectId);
        return tx.execute(ctx, () -> {
            Membership m = repo.find(subject, false).orElseThrow(this::notFound);
            ClaimsPublisher.Result r = publisher.publish(claims(ctx, m));
            repo.insertEvent(ctx.tenantId(), event(subject, "claims_publish", r.published() ? "published" : "not published: " + r.detail(), ctx, reason, now()));
            return r;
        });
    }

    private ClaimsPublisher.ClaimSet claims(TenantContext ctx, Membership m) {
        boolean active = m.status().equals("active");
        // The token carries LOGIN roles (what the module checks and FirebaseJwtConverter understand), not catalogue roles (D236, finding F1): map each
        // assigned catalogue role to its login role; catalogue-only roles have no login role yet and are left out (owner decision).
        List<String> roleList = new ArrayList<>();
        if (active) for (String catalogueRole : new LinkedHashSet<>(roles.activeRolesOf(m.subjectId()))) {
            String login = com.opeshealth.platform.domain.RoleCatalogueDefaults.JWT_ROLE_OF_MATRIX_ROLE.get(catalogueRole);
            if (login != null && !roleList.contains(login)) roleList.add(login);
        }
        return new ClaimsPublisher.ClaimSet(m.subjectId(), ctx.tenantId(), active ? m.facilityIds() : List.of(), roleList, active);
    }

    // ---- internals ---------------------------------------------------------------------------------------------------------------------

    private List<String> facilities(TenantContext ctx, List<String> in) {
        Set<String> out = new LinkedHashSet<>();
        if (in != null) for (String f : in) {
            String t = blank(f);
            if (t == null || t.length() > 64) throw new UserMembershipException(Kind.INVALID, "invalid facility id");
            if (!ctx.canAccessFacility(t)) throw new UserMembershipException(Kind.FORBIDDEN, "you cannot assign a facility you cannot access");
            out.add(t);
        }
        return List.copyOf(out);
    }

    /**
     * Finding F2 (D247): a facility id must be a facility of the caller's OWN tenant (platform.facilities under RLS), or "*" (whole tenant).
     * Another tenant's id is simply unknown here. Runs inside the tenant-bound transaction.
     */
    private void requireExisting(List<String> facilities) {
        List<String> real = facilities.stream().filter(f -> !f.equals(TenantContext.ALL_FACILITIES)).toList();
        if (!repo.existingFacilities(real).containsAll(real)) throw new UserMembershipException(Kind.INVALID, "unknown facility id");
    }

    /** A configured plan limit on active staff users: creating or reactivating one more must not exceed it. Runs inside the tenant-bound transaction. */
    private void requireStaffRoom() {
        Long max = entitlements.current().maxActiveStaffUsers();
        if (max != null) EntitlementLimits.requireRoomForOne("active staff users", max, repo.countActive());
    }

    private static String subject(String s) {
        String t = blank(s);
        if (t == null) throw new UserMembershipException(Kind.INVALID, "subjectId is required");
        if (t.length() > 120) throw new UserMembershipException(Kind.INVALID, "subjectId too long");
        return t;
    }

    private Event event(String subject, String action, String detail, TenantContext ctx, String reason, Instant now) {
        return new Event(UUID.randomUUID().toString(), subject, action, detail, ctx.actorId(), blank(reason), now);
    }

    private UserMembershipException notFound() { return new UserMembershipException(Kind.NOT_FOUND, "membership not found"); }

    private static void requireAdmin(TenantContext ctx) {
        if (!ctx.hasRole(ADMIN_ROLE)) throw new UserMembershipException(Kind.FORBIDDEN, "role not permitted");
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
}
