package com.opeshealth.workforce.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.application.WorkforceRepository.Page;
import com.opeshealth.workforce.domain.Credentials.*;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

/**
 * Staff licence register (module 70, BUILDING, D1390). Read: admin and clinician; write: admin (placeholder as for shifts, D45). Role is checked before anything else.
 * No licence rules are encoded: the alert window is supplied by the caller; the service only reports which active credentials expire on or before today + window.
 */
public class CredentialService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "hr_payroll");
    public static final Set<String> MANAGE_ROLES = Set.of("admin", "hr_payroll");

    public record CredentialInput(String facilityId, String staffId, String kind, String number, String issuer, LocalDate issuedOn, LocalDate expiresOn, String note) {}

    private final TenantScopedTransactions tx;
    private final CredentialRepository repo;
    private final WorkforceEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public CredentialService(TenantScopedTransactions tx, CredentialRepository repo, WorkforceEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public CredentialService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public Credential register(TenantContext ctx, CredentialInput in, String key) {
        requireRole(ctx, MANAGE_ROLES);
        requireFacility(ctx, in.facilityId());
        return tx.execute(ctx, () -> {
            String material = "credential|" + in;
            if (key != null && idempotency != null) {
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new WorkforceException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    var replayed = repo.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow();
                    requireFacility(ctx, replayed.facilityId());
                    return replayed;
                }
            }
            Instant now = now();
            Credential c = valid(() -> new Credential(UUID.randomUUID().toString(), in.facilityId(), in.staffId(), in.kind(), in.number(), in.issuer(), in.issuedOn(), in.expiresOn(), Status.ACTIVE, in.note(), ctx.actorId(), now, now, 1));
            try {
                repo.insert(ctx.tenantId(), c);
            } catch (org.springframework.dao.DuplicateKeyException e) {
                throw new WorkforceException(Kind.INVALID, "this credential is already registered for the person");
            }
            events.publish(ctx, c.facilityId(), c.id(), "staff_credential", "workforce.credential.registered", "{\"credentialId\":\"" + c.id() + "\"}");
            audit.record(ctx, c.facilityId(), "UPDATE_SYSTEM_CONFIG", c.id(), "workforce.credential.registered " + c.id());
            if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), c.id());
            return c;
        });
    }

    /** active <-> suspended, or revoke. {@code expectedVersion} is the If-Match value. */
    public Credential changeStatus(TenantContext ctx, String id, Status next, long expectedVersion) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> {
            Credential before = load(ctx, id, true);
            checkVersion(before, expectedVersion);
            Credential after = valid(() -> before.moveTo(next, now()));
            saveOrConflict(ctx, before, after);
            events.publish(ctx, before.facilityId(), id, "staff_credential", "workforce.credential." + next.db(), "{\"credentialId\":\"" + id + "\"}");
            audit.record(ctx, before.facilityId(), "UPDATE_SYSTEM_CONFIG", id, "workforce.credential." + next.db() + " " + id);
            return repo.find(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Credential renew(TenantContext ctx, String id, LocalDate newExpiry, long expectedVersion) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> {
            Credential before = load(ctx, id, true);
            checkVersion(before, expectedVersion);
            Credential after = valid(() -> before.renew(newExpiry, now()));
            if (newExpiry.isBefore(before.issuedOn())) throw new WorkforceException(Kind.INVALID, "expiresOn cannot be before issuedOn");
            saveOrConflict(ctx, before, after);
            events.publish(ctx, before.facilityId(), id, "staff_credential", "workforce.credential.renewed", "{\"credentialId\":\"" + id + "\"}");
            audit.record(ctx, before.facilityId(), "UPDATE_SYSTEM_CONFIG", id, "workforce.credential.renewed " + id);
            return repo.find(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Credential get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id, false));
    }

    public Page<Credential> list(TenantContext ctx, String staffId, Status status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), staffId, status, ctx.allowedFacilityIds(), cursor, clamp(limit)));
    }

    /** Active credentials with an expiry date, expiring on or before today (UTC) plus {@code withinDays}; already expired ones are included. The window is the caller's choice (no default): when it is absent every credential with an expiry date is listed, no window filter. */
    public Page<Credential> expiring(TenantContext ctx, Integer withinDays, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        LocalDate until = null;
        if (withinDays != null) {
            if (withinDays < 0 || withinDays > 3660) throw new WorkforceException(Kind.INVALID, "withinDays must be between 0 and 3660");
            until = LocalDate.now(clock.withZone(ZoneOffset.UTC)).plusDays(withinDays);
        }
        LocalDate bound = until;
        return tx.execute(ctx, () -> repo.expiring(ctx.tenantId(), bound, ctx.allowedFacilityIds(), cursor, clamp(limit)));
    }

    /** As above with the raw query value: the role is checked before the value is parsed. */
    public Page<Credential> expiring(TenantContext ctx, String rawWithinDays, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        Integer days = null;
        if (rawWithinDays != null && !rawWithinDays.isBlank()) {
            try { days = Integer.valueOf(rawWithinDays.trim()); } catch (NumberFormatException e) { throw new WorkforceException(Kind.INVALID, "withinDays must be an integer"); }
        }
        return expiring(ctx, days, cursor, limit);
    }

    private void saveOrConflict(TenantContext ctx, Credential before, Credential after) {
        if (!repo.save(ctx.tenantId(), before, after)) throw new WorkforceException(Kind.VERSION_CONFLICT, "credential changed concurrently");
    }

    private static int clamp(int limit) { return Math.max(1, Math.min(limit, 200)); }

    private static void checkVersion(Credential c, long expected) {
        if (c.version() != expected) throw new WorkforceException(Kind.VERSION_CONFLICT, "credential changed; reload and retry");
    }

    private Credential load(TenantContext ctx, String id, boolean forUpdate) {
        Credential c = repo.find(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "credential not found"));
        requireFacility(ctx, c.facilityId());
        return c;
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try { return s.get(); } catch (CredentialValidationException e) { throw new WorkforceException(Kind.INVALID, e.getMessage()); }
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new WorkforceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new WorkforceException(Kind.FORBIDDEN, "role not permitted");
    }
}
