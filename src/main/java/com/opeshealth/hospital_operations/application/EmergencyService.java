package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.application.OperationsRepository.Page;
import com.opeshealth.hospital_operations.domain.Emergency.*;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Emergency broadcasts (D483-D486): trigger, acknowledge, toggle checklist item, stand down, read. Roles are placeholders: act = admin|clinician; read =
 * admin|clinician|saas_admin. Delivery stays {@code queued}: this service only records the broadcast and publishes an outbox event; there is no push channel.
 * Only the trigger is audited (UPDATE_SYSTEM_CONFIG), as the TypeScript did (TriggerEmergencyModal); the other steps wrote no audit entry and none is invented.
 * Audit details carry ids only (the TypeScript wrote the title and location; the patient name never). Outbox events carry ids and the code only.
 */
public class EmergencyService {
    private AuditRecorder audit = AuditRecorder.NONE;

    public EmergencyService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    public static final Set<String> ACT_ROLES = Set.of("admin", "clinician");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");

    public record TriggerInput(String facilityId, Code codeType, String title, String location, String wardId, String patientId, String patientName, String initiatorName, String initiatorRole, String notes) {}

    private final TenantScopedTransactions tx;
    private final EmergencyRepository repo;
    private final PatientDirectory patients;
    private final OperationsEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public EmergencyService(TenantScopedTransactions tx, EmergencyRepository repo, PatientDirectory patients, OperationsEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public Broadcast trigger(TenantContext ctx, TriggerInput in, String key) {
        requireRole(ctx, ACT_ROLES);
        if (in.facilityId() == null || in.facilityId().isBlank()) throw new OperationsException(Kind.INVALID, "facilityId is required");
        requireFacility(ctx, in.facilityId());
        return tx.execute(ctx, () -> {
            String material = "emergency|" + in;
            if (key != null && idempotency != null) {
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new OperationsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
                }
            }
            if (in.patientId() != null && !in.patientId().isBlank()) {
                PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new OperationsException(Kind.NOT_FOUND, "patient not found"));
                if (pt.facilityId() != null && !pt.facilityId().equals(in.facilityId())) throw new OperationsException(Kind.INVALID, "patient is registered in another facility");
            }
            Broadcast b = valid(() -> Broadcast.trigger(UUID.randomUUID().toString(), in.facilityId(), in.codeType(), in.title(), in.location(), blank(in.wardId()), blank(in.patientId()), blank(in.patientName()),
                    in.initiatorName(), in.initiatorRole(), ctx.actorId(), blank(in.notes()), now()));
            repo.insert(ctx.tenantId(), b);
            events.publish(ctx, b.facilityId(), b.id(), "emergency_broadcast", "hospital_operations.emergency_broadcast.triggered", "{\"broadcastId\":\"" + b.id() + "\",\"codeType\":\"" + b.codeType().db() + "\"}");
            audit.record(ctx, b.facilityId(), "UPDATE_SYSTEM_CONFIG", b.id(), "Transmitted emergency broadcast " + b.id() + ", code " + b.codeType().db());
            if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), b.id());
            return b;
        });
    }

    public Broadcast acknowledge(TenantContext ctx, String id, String responderName, String role) {
        requireRole(ctx, ACT_ROLES);
        return tx.execute(ctx, () -> {
            Broadcast before = open(ctx, id);
            Broadcast after = valid(() -> before.acknowledged(responderName, role, now()));
            if (after == before) return before;   // already acknowledged by this name: nothing changes (TypeScript no-op)
            persist(ctx, before, after, "hospital_operations.emergency_broadcast.acknowledged");
            return repo.find(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Broadcast toggleChecklist(TenantContext ctx, String id, String itemId, String responderName, String key) {
        requireRole(ctx, ACT_ROLES);
        return tx.execute(ctx, () -> {
            String material = "emergency-toggle|" + id + "|" + itemId + "|" + responderName;
            if (key != null && idempotency != null) {
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new OperationsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access   // a toggle is not idempotent by nature: a retry must not flip it back
                }
            }
            Broadcast before = open(ctx, id);
            Broadcast after = valid(() -> before.toggled(itemId, responderName, now()));
            persist(ctx, before, after, "hospital_operations.emergency_broadcast.checklist_toggled");
            if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), id);
            return repo.find(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Broadcast standDown(TenantContext ctx, String id, String resolverName) {
        requireRole(ctx, ACT_ROLES);
        return tx.execute(ctx, () -> {
            Broadcast before = open(ctx, id);
            Broadcast after = valid(() -> before.resolved(resolverName, now()));
            persist(ctx, before, after, "hospital_operations.emergency_broadcast.resolved");
            return repo.find(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Broadcast get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Broadcast b = repo.find(ctx.tenantId(), id, false).orElseThrow(() -> new OperationsException(Kind.NOT_FOUND, "emergency broadcast not found"));
            requireFacility(ctx, b.facilityId());
            return b;
        });
    }

    public Page<Broadcast> list(TenantContext ctx, Status status, Code code, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), status, code, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------
    /** Loads for update (serializes concurrent responders) and refuses a resolved broadcast. */
    private Broadcast open(TenantContext ctx, String id) {
        Broadcast b = repo.find(ctx.tenantId(), id, true).orElseThrow(() -> new OperationsException(Kind.NOT_FOUND, "emergency broadcast not found"));
        requireFacility(ctx, b.facilityId());
        if (b.isResolved()) throw new OperationsException(Kind.CONFLICT, "the emergency broadcast is already resolved");
        return b;
    }

    private void persist(TenantContext ctx, Broadcast before, Broadcast after, String eventType) {
        if (!repo.save(ctx.tenantId(), before, after)) throw new OperationsException(Kind.VERSION_CONFLICT, "emergency broadcast changed concurrently");
        events.publish(ctx, before.facilityId(), before.id(), "emergency_broadcast", eventType, "{\"broadcastId\":\"" + before.id() + "\"}");
    }

    private static <T> T valid(Supplier<T> s) {
        try {
            return s.get();
        } catch (EmergencyValidationException e) {
            throw new OperationsException(Kind.INVALID, e.getMessage());
        }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new OperationsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OperationsException(Kind.FORBIDDEN, "role not permitted");
    }
}
