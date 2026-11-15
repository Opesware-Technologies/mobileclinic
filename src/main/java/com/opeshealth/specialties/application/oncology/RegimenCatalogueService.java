package com.opeshealth.specialties.application.oncology;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.SpecialtiesEvents;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.domain.oncology.Regimens.Regimen;
import com.opeshealth.specialties.domain.oncology.Regimens.RegimenValidationException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * The clinic's own oncology regimen catalogue (D529): admin writes, admin|clinician read. Empty by default; the platform seeds nothing.
 * Tenant-wide (no facility). Entries are deactivated, never deleted, so recorded forms keep their reference.
 */
public class RegimenCatalogueService {
    public static final Set<String> WRITE_ROLES = Set.of("admin");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician");

    public record RegimenInput(String name, String description, Boolean active) {}

    private final TenantScopedTransactions tx;
    private final RegimenRepository repo;
    private final SpecialtiesEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public RegimenCatalogueService(TenantScopedTransactions tx, RegimenRepository repo, SpecialtiesEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public RegimenCatalogueService withAudit(AuditRecorder audit) { this.audit = Objects.requireNonNull(audit, "audit"); return this; }

    public Regimen create(TenantContext ctx, RegimenInput in, String idempotencyKey) {
        requireRole(ctx, WRITE_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new SpecialtiesException(Kind.INVALID, "Idempotency-Key header is required");
        if (in == null) throw new SpecialtiesException(Kind.INVALID, "body is required");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("oncology-regimen|" + in);
            if (idempotency != null) {
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new SpecialtiesException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return repo.find(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                }
            }
            Regimen r;
            try {
                Instant now = now();
                r = new Regimen(UUID.randomUUID().toString(), in.name(), in.description(), in.active() == null || in.active(), ctx.actorId(), now, ctx.actorId(), now, 1);
            } catch (RegimenValidationException e) {
                throw new SpecialtiesException(Kind.INVALID, e.getMessage());
            }
            repo.insert(ctx.tenantId(), r);
            events.publish(ctx, null, r.id(), "oncology_regimen", "specialties.oncology.regimen_created", "{\"regimenId\":\"" + r.id() + "\",\"version\":1}");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", r.id(), "Added oncology regimen catalogue entry " + r.id());
            if (idempotency != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, r.id());
            return r;
        });
    }

    public Regimen update(TenantContext ctx, String id, Long expectedVersion, RegimenInput in) {
        requireRole(ctx, WRITE_ROLES);
        if (expectedVersion == null) throw new SpecialtiesException(Kind.INVALID, "If-Match header (record version) is required");
        if (in == null) throw new SpecialtiesException(Kind.INVALID, "body is required");
        return tx.execute(ctx, () -> {
            Regimen cur = repo.find(ctx.tenantId(), id).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "regimen not found"));
            if (cur.version() != expectedVersion) throw new SpecialtiesException(Kind.PRECONDITION_FAILED, "version mismatch (current " + cur.version() + ")");
            Regimen next;
            try {
                next = cur.revise(in.name(), in.description(), in.active() == null ? cur.active() : in.active(), ctx.actorId(), now());
            } catch (RegimenValidationException e) {
                throw new SpecialtiesException(Kind.INVALID, e.getMessage());
            }
            if (!repo.update(ctx.tenantId(), next, expectedVersion)) throw new SpecialtiesException(Kind.PRECONDITION_FAILED, "version mismatch");
            events.publish(ctx, null, next.id(), "oncology_regimen", "specialties.oncology.regimen_updated", "{\"regimenId\":\"" + next.id() + "\",\"version\":" + next.version() + "}");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", next.id(), "Changed oncology regimen catalogue entry " + next.id());
            return next;
        });
    }

    public Regimen get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.find(ctx.tenantId(), id).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "regimen not found")));
    }

    public Page<Regimen> list(TenantContext ctx, Boolean active, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        if (cursor != null && !cursor.isBlank() && !cursor.matches("[A-Za-z0-9_-]{1,400}")) throw new SpecialtiesException(Kind.INVALID, "invalid cursor");
        try {
            return tx.execute(ctx, () -> repo.list(ctx.tenantId(), active, cursor, Math.max(1, Math.min(limit, 200))));
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException | java.time.format.DateTimeParseException e) {
            throw new SpecialtiesException(Kind.INVALID, "invalid cursor");
        }
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new SpecialtiesException(Kind.FORBIDDEN, "role not permitted");
    }
}
