package com.opeshealth.workforce.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.application.WorkforceRepository.Page;
import com.opeshealth.workforce.domain.Shifts.*;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

/**
 * Staff shift roster. Reading: admin and clinician (a roster is operational, not personnel data); creating and changing status: admin only (placeholder, D45; no rota-manager role exists yet).
 * A person cannot hold two overlapping shifts (absent shifts free their slot); the database exclusion constraint is the final guard against races.
 */
public class ShiftService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public ShiftService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "hr_payroll");
    public static final Set<String> MANAGE_ROLES = Set.of("admin", "hr_payroll");

    public record ShiftInput(String facilityId, String userId, String userName, Instant startTime, Instant endTime, String role, String assignedArea) {}

    private final TenantScopedTransactions tx;
    private final WorkforceRepository repo;
    private final WorkforceEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public ShiftService(TenantScopedTransactions tx, WorkforceRepository repo, WorkforceEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public Shift schedule(TenantContext ctx, ShiftInput in, String key) {
        requireRole(ctx, MANAGE_ROLES);
        requireFacility(ctx, in.facilityId());
        return tx.execute(ctx, () -> {
            String material = "shift|" + in;
            if (key != null && idempotency != null) {
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new WorkforceException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.findShift(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
                }
            }
            Shift s = valid(() -> new Shift(UUID.randomUUID().toString(), in.facilityId(), in.userId(), in.userName(), in.startTime(), in.endTime(), in.role(), in.assignedArea(), ShiftStatus.SCHEDULED, ctx.actorId(), now(), 1));
            if (repo.overlappingShiftExists(ctx.tenantId(), s.userId(), s.startTime(), s.endTime())) throw new WorkforceException(Kind.SHIFT_OVERLAP, "the person already has a shift overlapping this period");
            try {
                repo.insertShift(ctx.tenantId(), s);
            } catch (org.springframework.dao.DataIntegrityViolationException e) {
                throw new WorkforceException(Kind.SHIFT_OVERLAP, "the person already has a shift overlapping this period");
            }
            events.publish(ctx, s.facilityId(), s.id(), "staff_shift", "workforce.shift.scheduled", "{\"shiftId\":\"" + s.id() + "\"}");
            audit.record(ctx, s.facilityId(), "CREATE_SHIFT", s.id(), "Created shift " + s.id());
            if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), s.id());
            return s;
        });
    }

    public Shift start(TenantContext ctx, String id) { return move(ctx, id, ShiftStatus.ACTIVE, "started"); }
    public Shift complete(TenantContext ctx, String id) { return move(ctx, id, ShiftStatus.COMPLETED, "completed"); }
    /** Replaces deletion: a cancelled or missed shift is kept and marked absent. */
    public Shift markAbsent(TenantContext ctx, String id) { return move(ctx, id, ShiftStatus.ABSENT, "absent"); }

    private Shift move(TenantContext ctx, String id, ShiftStatus next, String what) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> {
            Shift before = load(ctx, id, true);
            Shift after = valid(() -> before.moveTo(next));
            if (!repo.saveShift(ctx.tenantId(), before, after)) throw new WorkforceException(Kind.VERSION_CONFLICT, "shift changed concurrently");
            events.publish(ctx, before.facilityId(), id, "staff_shift", "workforce.shift." + what, "{\"shiftId\":\"" + id + "\"}");
            return repo.findShift(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Shift get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id, false));
    }

    public Page<Shift> list(TenantContext ctx, String userId, ShiftStatus status, Instant from, Instant to, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.shifts(ctx.tenantId(), userId, status, from, to, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    private Shift load(TenantContext ctx, String id, boolean forUpdate) {
        Shift s = repo.findShift(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "shift not found"));
        requireFacility(ctx, s.facilityId());
        return s;
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (ShiftValidationException e) {
            throw new WorkforceException(Kind.INVALID, e.getMessage());
        }
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new WorkforceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new WorkforceException(Kind.FORBIDDEN, "role not permitted");
    }
}
