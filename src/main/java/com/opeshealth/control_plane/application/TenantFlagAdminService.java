package com.opeshealth.control_plane.application;

import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.TenantFlagRepository.Change;
import com.opeshealth.control_plane.application.TenantFlagRepository.Flag;
import com.opeshealth.control_plane.domain.ControlPlane;
import com.opeshealth.governance.application.AuditTrail;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.ApiModules;
import com.opeshealth.platform.domain.TenantContext;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Set/clear or read a tenant's {@code api.<module>} switch (D201). platform_admin only; only the fixed module list; one transaction with the database actor
 * guard bound; the platform audit chain (CONFIG_UPDATED: who, tenant, flag, old and new value) is written in the SAME transaction, so no audit row means no change.
 * Idempotency-Key is required for writes: the same key with the same request replays without a second write or audit row, a different request is a conflict.
 */
public class TenantFlagAdminService {
    public record FlagState(String module, boolean enabled, boolean explicit) {}

    public record TenantFlags(String tenantId, List<FlagState> flags) {}

    public record Result(String tenantId, FlagState flag, FlagState previous, boolean replayed) {}

    private final TenantScopedTransactions tx;
    private final ControlPlaneRepository cp;
    private final TenantFlagRepository repo;
    private final AuditTrail audit;
    private final IdempotencyKeys idem;

    public TenantFlagAdminService(TenantScopedTransactions tx, ControlPlaneRepository cp, TenantFlagRepository repo, AuditTrail audit, IdempotencyKeys idem) {
        this.tx = tx; this.cp = cp; this.repo = repo; this.audit = audit; this.idem = idem;
    }

    private static void requirePlatformAdmin(TenantContext ctx) {
        if (!ctx.hasRole(ControlPlane.PLATFORM_ADMIN_ROLE)) throw new ControlPlaneException(Kind.FORBIDDEN, "role not permitted");
    }

    private static String tenant(String id) {
        try { return ControlPlane.tenantId(id); } catch (RuntimeException e) { throw new ControlPlaneException(Kind.INVALID, "invalid tenant id"); }
    }

    private static String module(String m) {
        if (!ApiModules.isModule(m)) throw new ControlPlaneException(Kind.INVALID, "unknown api module; allowed: " + String.join(", ", ApiModules.ALL));
        return m;
    }

    private static FlagState st(Flag f) { return new FlagState(f.module(), f.enabled(), f.explicit()); }

    public TenantFlags read(TenantContext ctx, String tenantId) {
        requirePlatformAdmin(ctx);
        String t = tenant(tenantId);
        return tx.execute(ctx, () -> {
            cp.bindActor(ctx.actorId());
            List<Flag> fs = repo.flags(t);
            if (fs.isEmpty()) throw new ControlPlaneException(Kind.NOT_FOUND, "tenant not found");
            return new TenantFlags(t, fs.stream().map(TenantFlagAdminService::st).toList());
        });
    }

    /** @param enabled true/false sets the flag, null clears it (back to the default OFF). */
    public Result change(TenantContext ctx, String tenantId, String moduleName, Boolean enabled, String idempotencyKey) {
        requirePlatformAdmin(ctx);
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 200) throw new ControlPlaneException(Kind.INVALID, "Idempotency-Key header is required");
        String t = tenant(tenantId);
        String m = module(moduleName);
        if (t.equals(ctx.tenantId()) && "platform_admin".equals(m) && !Boolean.TRUE.equals(enabled))
            throw new ControlPlaneException(Kind.CONFLICT, "the platform administrator's own tenant cannot switch off the control plane");
        String key = "tenant-flag:" + idempotencyKey;
        String hash = IdempotencyKeys.sha256(t + "|" + m + "|" + enabled);
        return tx.execute(ctx, () -> {
            cp.bindActor(ctx.actorId());
            var prior = idem.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new ControlPlaneException(Kind.CONFLICT, "Idempotency-Key was used with a different request");
                Flag now = repo.flags(t).stream().filter(f -> f.module().equals(m)).findFirst().orElseThrow(() -> new ControlPlaneException(Kind.NOT_FOUND, "tenant not found"));
                return new Result(t, st(now), null, true);
            }
            Change c = repo.set(t, m, enabled);
            if (!c.found()) throw new ControlPlaneException(Kind.NOT_FOUND, "tenant not found");
            Set<String> roles = new HashSet<>(ctx.roles());
            roles.add("saas_admin");   // the platform chain's writer role (see ControlPlaneService); internal, never returned
            TenantContext actx = new TenantContext(ctx.tenantId(), ctx.allowedFacilityIds(), ctx.actorId(), roles, ctx.mfaVerified());
            audit.recordPlatform(actx, "CONFIG_UPDATED", null, null, "Tenant " + t + " flag " + ApiModules.flag(m) + " changed from " + describe(c.before()) + " to " + describe(c.after())
                    + (enabled == null ? " (cleared)" : ""));
            idem.remember(ctx.tenantId(), key, hash, t + "|" + m);
            return new Result(t, st(c.after()), st(c.before()), false);
        });
    }

    private static String describe(Flag f) { return f.explicit() ? (f.enabled() ? "on" : "off") : "unset (off)"; }
}
