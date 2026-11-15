package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.domain.FacilityAccount;
import com.opeshealth.hospital_operations.domain.FacilityAccount.Patch;
import com.opeshealth.hospital_operations.domain.FacilityAccount.Profile;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;

/**
 * The tenant's facility account profile (D591): read and partial update, the port of {@code getFacilityAccount} / {@code updateFacilityAccount}. The TypeScript
 * merge ({@code {...current, ...updates}}) is kept: absent fields keep their value. The update is audited as {@code UPDATE_FACILITY}, as the TypeScript logs it;
 * the read is not audited (the TypeScript did not). Optimistic concurrency: {@code expectedVersion} must equal the stored version (0 = no profile yet).
 * Roles are placeholders (D37): read admin|clinician|saas_admin, write admin. The profile is tenant-wide (no facility id), so no facility scope applies.
 */
public class FacilityAccountService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin");

    private final TenantScopedTransactions tx;
    private final FacilityAccountRepository repo;
    private final OperationsEvents events;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public FacilityAccountService(TenantScopedTransactions tx, FacilityAccountRepository repo, OperationsEvents events, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.clock = clock;
    }

    public FacilityAccountService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    public Profile get(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.find(ctx.tenantId())).orElseThrow(() -> new OperationsException(Kind.NOT_FOUND, "facility account not configured"));
    }

    public Profile update(TenantContext ctx, Patch patch, Long expectedVersion) {
        requireRole(ctx, WRITE_ROLES);
        if (patch == null) throw new OperationsException(Kind.INVALID, "request body is required");
        if (expectedVersion == null) throw new OperationsException(Kind.INVALID, "expectedVersion is required (0 when no profile exists yet)");
        return tx.execute(ctx, () -> {
            Optional<Profile> cur = repo.find(ctx.tenantId());
            long stored = cur.map(Profile::version).orElse(0L);
            if (stored != expectedVersion) throw new OperationsException(Kind.VERSION_CONFLICT, "facility account was changed (version " + stored + ")");
            Instant at = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Profile next;
            try {
                next = FacilityAccount.merge(cur.orElse(null), patch, stored + 1, at, ctx.actorId());
            } catch (FacilityAccount.InvalidException e) {
                throw new OperationsException(Kind.INVALID, e.getMessage());
            }
            if (cur.isEmpty()) repo.insert(ctx.tenantId(), next);
            else if (!repo.update(ctx.tenantId(), next, stored)) throw new OperationsException(Kind.VERSION_CONFLICT, "facility account was changed concurrently");
            audit.record(ctx, null, "UPDATE_FACILITY", ctx.tenantId(), "Updated facility account profile: " + next.facilityName());
            events.publish(ctx, null, ctx.tenantId(), "facility_account", "hospital_operations.facility_account.updated", "{\"version\":" + next.version() + "}");
            return next;
        });
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OperationsException(Kind.FORBIDDEN, "role not permitted");
    }
}
