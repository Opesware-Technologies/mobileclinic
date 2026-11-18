package com.opeshealth.platform.application;

import com.opeshealth.platform.application.RoleException.Kind;
import com.opeshealth.platform.application.RoleRepository.*;
import com.opeshealth.platform.domain.RoleCatalogueDefaults;
import com.opeshealth.platform.domain.RoleCatalogueDefaults.PermissionDef;
import com.opeshealth.platform.domain.RoleCatalogueDefaults.RoleDef;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tenant-scoped role catalogue + permission checker. Management is admin only and cannot escalate: a caller may change or hand out a role
 * only when it already holds that role, or already holds every permission the role carries; and may switch a permission ON only when it
 * holds that permission itself. Assignments and permission changes are append-only events.
 */
public class RoleCatalogueService implements PermissionChecker {
    public static final String ADMIN_ROLE = "admin";

    public record PermissionState(String code, String label, boolean allowed) {}

    public record RoleView(String roleKey, String name, String badge, String description, List<PermissionState> permissions, String etag) {}

    /** Strong validator of a role's permission state (SHA-256 over roleKey and the ordered code:allowed pairs), quoted for ETag / If-Match. Pure, golden-vector tested. */
    public static String etagOf(String roleKey, List<PermissionState> permissions) {
        StringBuilder b = new StringBuilder(roleKey);
        for (PermissionState p : permissions) b.append('|').append(p.code()).append(':').append(p.allowed());
        return "\"" + IdempotencyKeys.sha256(b.toString()).substring(0, 32) + "\"";
    }

    /** True when the If-Match header value matches (a list of quoted or bare validators, or {@code *}). */
    public static boolean ifMatchSatisfied(String ifMatch, String currentEtag) {
        for (String t : ifMatch.split(",")) {
            String v = t.trim();
            if (v.equals("*") || v.equals(currentEtag) || ("\"" + v + "\"").equals(currentEtag)) return true;
        }
        return false;
    }

    private record Held(Set<String> roles, Set<String> permissions) {}

    private final TenantScopedTransactions tx;
    private final RoleRepository repo;
    private final Clock clock;
    private final AuditRecorder audit;

    public RoleCatalogueService(TenantScopedTransactions tx, RoleRepository repo, Clock clock) { this(tx, repo, clock, AuditRecorder.NONE); }

    /** {@code audit}: the governance tenant chain; every effective permission change is ALSO written there (UPDATE_RBAC) in the same transaction. */
    public RoleCatalogueService(TenantScopedTransactions tx, RoleRepository repo, Clock clock, AuditRecorder audit) {
        this.tx = tx;
        this.repo = repo;
        this.clock = clock;
        this.audit = audit == null ? AuditRecorder.NONE : audit;
    }

    // ---- PermissionChecker -------------------------------------------------------------------------------------------------------------

    @Override
    public Set<String> effectivePermissions(TenantContext ctx) {
        return tx.execute(ctx, () -> {
            seed(ctx);
            return effectiveOf(ctx, held(ctx, ctx.actorId()));
        });
    }

    /** Catalogue roles of a subject: the JWT-mapped matrix roles (only for the caller's own token) plus active assignments. */
    private Held held(TenantContext ctx, String subject) {
        Set<String> roles = new LinkedHashSet<>();
        if (subject.equals(ctx.actorId()))
            for (String r : ctx.roles()) {
                String m = RoleCatalogueDefaults.MATRIX_ROLE_OF_JWT_ROLE.get(r);
                if (m != null) roles.add(m);
            }
        roles.addAll(repo.activeRolesOf(subject));
        Map<String, Map<String, Boolean>> matrix = repo.permissionMatrix();
        Set<String> perms = new LinkedHashSet<>();
        for (String r : roles)
            for (var e : matrix.getOrDefault(r, Map.of()).entrySet()) if (e.getValue()) perms.add(e.getKey());
        return new Held(roles, perms);
    }

    private static Set<String> effectiveOf(TenantContext ctx, Held mine) {
        Set<String> out = new LinkedHashSet<>(LegacyRoleAdapter.markersOf(ctx.roles()));
        for (String r : ctx.roles()) out.addAll(RoleCatalogueDefaults.SERVER_PERMISSIONS.getOrDefault(r, Set.of()));
        out.addAll(mine.permissions());
        return out;
    }

    // ---- reads -------------------------------------------------------------------------------------------------------------------------

    public List<RoleView> listRoles(TenantContext ctx) {
        requireAdmin(ctx);
        return tx.execute(ctx, () -> {
            seed(ctx);
            return views();
        });
    }

    public List<AssignmentEvent> assignmentHistory(TenantContext ctx, String subjectId, String roleKey, int limit) {
        requireAdmin(ctx);
        return tx.execute(ctx, () -> repo.assignmentHistory(blank(subjectId), blank(roleKey), bounded(limit)));
    }

    public List<PermissionEvent> permissionHistory(TenantContext ctx, String roleKey, int limit) {
        requireAdmin(ctx);
        return tx.execute(ctx, () -> repo.permissionHistory(blank(roleKey), bounded(limit)));
    }

    public Set<String> activeAssignments(TenantContext ctx, String subjectId) {
        requireAdmin(ctx);
        if (blank(subjectId) == null) throw new RoleException(Kind.INVALID, "subjectId is required");
        return tx.execute(ctx, () -> repo.activeRolesOf(subjectId.trim()));
    }

    // ---- writes ------------------------------------------------------------------------------------------------------------------------

    /** The TypeScript toggleRbacPermission, but explicit (allowed true/false), audited and escalation-checked. */
    public RoleView setPermission(TenantContext ctx, String roleKey, String code, boolean allowed, String reason) { return setPermission(ctx, roleKey, code, allowed, reason, null); }

    /** Role check first. {@code ifMatch} (null = unconditional, as before) must match the role's current etag, else 412 (lost update on the permission matrix). */
    public RoleView setPermission(TenantContext ctx, String roleKey, String code, boolean allowed, String reason, String ifMatch) {
        requireAdmin(ctx);
        return tx.execute(ctx, () -> {
            seed(ctx);
            repo.lockRolePermissions(roleKey);   // serialises changes of one role: the escalation check and If-Match below see committed state, not a stale snapshot
            Map<String, Map<String, Boolean>> matrix = repo.permissionMatrix();
            Map<String, Boolean> role = matrix.get(roleKey);
            if (role == null) throw new RoleException(Kind.NOT_FOUND, "unknown role");
            if (!role.containsKey(code)) throw new RoleException(Kind.INVALID, "unknown permission for this role");
            Held mine = held(ctx, ctx.actorId());
            Set<String> effective = effectiveOf(ctx, mine);
            requireManageable(roleKey, role, mine, effective);
            if (ifMatch != null) {
                String current = views().stream().filter(v -> v.roleKey().equals(roleKey)).findFirst().orElseThrow().etag();
                if (!ifMatchSatisfied(ifMatch, current)) throw new RoleException(Kind.PRECONDITION_FAILED, "the role changed since it was read (If-Match)");
            }
            if (allowed && !effective.contains(code)) throw new RoleException(Kind.FORBIDDEN, "cannot grant a permission you do not hold");
            Instant now = now();
            if (repo.setPermission(roleKey, code, allowed, now, ctx.actorId())) {
                repo.insertPermissionEvent(ctx.tenantId(), new PermissionEvent(UUID.randomUUID().toString(), roleKey, code, allowed, ctx.actorId(), blank(reason), now));
                // governance hash chain too (same transaction: no chain entry, no change). The free-text reason stays in the permission event only.
                audit.record(ctx, null, "UPDATE_RBAC", roleKey, "Role " + roleKey + ": permission " + code + (allowed ? " granted" : " revoked")
                        + (ifMatch == null ? " (unconditional: no If-Match, deprecated)" : " (If-Match)"));
            }
            return views().stream().filter(v -> v.roleKey().equals(roleKey)).findFirst().orElseThrow();
        });
    }

    public Set<String> grantRole(TenantContext ctx, String subjectId, String roleKey, String reason) { return change(ctx, subjectId, roleKey, "grant", reason); }

    public Set<String> revokeRole(TenantContext ctx, String subjectId, String roleKey, String reason) { return change(ctx, subjectId, roleKey, "revoke", reason); }

    private Set<String> change(TenantContext ctx, String subjectId, String roleKey, String action, String reason) {
        requireAdmin(ctx);
        String subject = blank(subjectId);
        if (subject == null) throw new RoleException(Kind.INVALID, "subjectId is required");
        if (subject.length() > 120) throw new RoleException(Kind.INVALID, "subjectId too long");
        return tx.execute(ctx, () -> {
            seed(ctx);
            Map<String, Boolean> role = repo.permissionMatrix().get(roleKey);
            if (role == null) throw new RoleException(Kind.NOT_FOUND, "unknown role");
            Held mine = held(ctx, ctx.actorId());
            requireManageable(roleKey, role, mine, effectiveOf(ctx, mine));
            boolean heldNow = repo.activeRolesOf(subject).contains(roleKey);
            if (action.equals("grant") != heldNow) // idempotent: granting a held role / revoking an unheld one writes nothing
                repo.insertAssignmentEvent(ctx.tenantId(), new AssignmentEvent(UUID.randomUUID().toString(), subject, roleKey, action, ctx.actorId(), blank(reason), now()));
            return repo.activeRolesOf(subject);
        });
    }

    // ---- internals ---------------------------------------------------------------------------------------------------------------------

    /** Escalation guard: hold the role, or hold every permission it currently carries. */
    private static void requireManageable(String roleKey, Map<String, Boolean> rolePerms, Held mine, Set<String> effective) {
        if (mine.roles().contains(roleKey)) return;
        for (var e : rolePerms.entrySet())
            if (e.getValue() && !effective.contains(e.getKey())) throw new RoleException(Kind.FORBIDDEN, "cannot manage a role you do not hold");
    }

    private List<RoleView> views() {
        Map<String, Map<String, Boolean>> matrix = repo.permissionMatrix();
        List<RoleView> out = new ArrayList<>();
        for (RoleRow r : repo.roles()) {
            List<PermissionState> ps = new ArrayList<>();
            for (PermissionDef d : RoleCatalogueDefaults.MATRIX_PERMISSIONS) {
                Boolean a = matrix.getOrDefault(r.roleKey(), Map.of()).get(d.code());
                if (a != null) ps.add(new PermissionState(d.code(), d.label(), a));
            }
            out.add(new RoleView(r.roleKey(), r.name(), r.badge(), r.description(), ps, etagOf(r.roleKey(), ps)));
        }
        return out;
    }

    /** Lazily installs the TypeScript defaults for a tenant (idempotent; the seed is not a history event). */
    private void seed(TenantContext ctx) {
        if (repo.roleCount(ctx.tenantId()) > 0) return;
        Instant now = now();
        int order = 0;
        for (RoleDef r : RoleCatalogueDefaults.ROLES) {
            repo.insertRole(ctx.tenantId(), new RoleRow(r.roleKey(), r.name(), r.badge(), r.description(), order++), now);
            for (PermissionDef p : RoleCatalogueDefaults.MATRIX_PERMISSIONS)
                repo.insertRolePermission(ctx.tenantId(), r.roleKey(), p.code(), r.allowed().contains(p.code()), now, "seed");
        }
    }

    /** Lets a controller refuse a non-admin BEFORE reading the body. */
    public static void requireAdminRole(TenantContext ctx) { requireAdmin(ctx); }

    private static void requireAdmin(TenantContext ctx) {
        if (!ctx.hasRole(ADMIN_ROLE)) throw new RoleException(Kind.FORBIDDEN, "role not permitted");
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
}
