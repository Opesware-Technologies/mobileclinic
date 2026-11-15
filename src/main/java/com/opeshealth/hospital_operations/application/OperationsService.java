package com.opeshealth.hospital_operations.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.application.OperationsRepository.Page;
import com.opeshealth.hospital_operations.domain.Operations.*;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

/**
 * Resources and bookings. Roles are placeholders (D44): manage resources = admin; book and cancel = admin|clinician; read = admin|clinician|saas_admin.
 * Bookings of one resource are serialized by locking the resource row, so two requests cannot both take the same slot.
 */
public class OperationsService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public OperationsService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> BOOK_ROLES = Set.of("admin", "clinician");
    public static final Set<String> MANAGE_ROLES = Set.of("admin");

    public record ResourceInput(String facilityId, String name, Category category, String description, ResourceStatus status, String location) {}
    public record BookingInput(String resourceId, String purpose, String patientId, Instant startTime, Instant endTime) {}

    private final TenantScopedTransactions tx;
    private final OperationsRepository repo;
    private final PatientDirectory patients;
    private final OperationsEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public OperationsService(TenantScopedTransactions tx, OperationsRepository repo, PatientDirectory patients, OperationsEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    // ---- resources --------------------------------------------------------------------------------------------------------
    public Resource createResource(TenantContext ctx, ResourceInput in, String key) {
        requireRole(ctx, MANAGE_ROLES);
        requireFacility(ctx, in.facilityId());
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "resource|" + in);
            if (replay != null) { var replayed = repo.findResource(ctx.tenantId(), replay, false).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
            Resource r = valid(() -> new Resource(UUID.randomUUID().toString(), in.facilityId(), in.name() == null ? null : in.name().trim(), in.category(), in.description(), in.status(), in.location(), ctx.actorId(), now(), 1));
            if (repo.resourceNameExists(ctx.tenantId(), r.facilityId(), r.name())) throw new OperationsException(Kind.INVALID, "a resource with this name already exists");
            repo.insertResource(ctx.tenantId(), r);
            events.publish(ctx, r.facilityId(), r.id(), "resource", "hospital_operations.resource.created", "{\"resourceId\":\"" + r.id() + "\"}");
            remember(ctx, key, "resource|" + in, r.id());
            return r;
        });
    }

    /** Changes the editable details and the availability status (existing bookings are kept; no new booking is accepted while not available). */
    public Resource updateResource(TenantContext ctx, String id, String description, String location, ResourceStatus status) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> {
            Resource before = loadResource(ctx, id, true);
            Resource after = valid(() -> new Resource(id, before.facilityId(), before.name(), before.category(), description == null ? before.description() : description, status == null ? before.status() : status,
                    location == null ? before.location() : location, before.createdByActor(), before.createdAt(), before.version()));
            if (!repo.saveResource(ctx.tenantId(), before, after)) throw new OperationsException(Kind.VERSION_CONFLICT, "resource changed concurrently");
            events.publish(ctx, before.facilityId(), id, "resource", "hospital_operations.resource.updated", "{\"resourceId\":\"" + id + "\",\"status\":\"" + after.status().db() + "\"}");
            return repo.findResource(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Resource getResource(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> loadResource(ctx, id, false));
    }

    public Page<Resource> resources(TenantContext ctx, Category category, ResourceStatus status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.resources(ctx.tenantId(), category, status, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    // ---- bookings ---------------------------------------------------------------------------------------------------------
    public Booking book(TenantContext ctx, BookingInput in, String key) {
        requireRole(ctx, BOOK_ROLES);
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "booking|" + in);
            if (replay != null) { var replayed = repo.findBooking(ctx.tenantId(), replay, false).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
            Resource res = loadResource(ctx, in.resourceId(), true);                 // row lock: serializes bookings of this resource
            if (res.status() != ResourceStatus.AVAILABLE) throw new OperationsException(Kind.INVALID, "the resource is " + res.status().db() + " and cannot be booked");
            if (in.patientId() != null && patients.find(ctx, in.patientId()).isEmpty()) throw new OperationsException(Kind.NOT_FOUND, "patient not found");
            Booking b = valid(() -> new Booking(UUID.randomUUID().toString(), res.facilityId(), res.id(), in.purpose(), blank(in.patientId()), in.startTime(), in.endTime(), ctx.actorId(), BookingStatus.CONFIRMED, null, now(), 1));
            var clash = repo.overlapping(ctx.tenantId(), res.id(), b.startTime(), b.endTime());
            if (!clash.isEmpty()) throw new OperationsException(Kind.CONFLICT, "the resource is already booked from " + clash.get(0).startTime() + " to " + clash.get(0).endTime());
            repo.insertBooking(ctx.tenantId(), b);
            events.publish(ctx, b.facilityId(), b.id(), "booking", "hospital_operations.booking.confirmed", "{\"bookingId\":\"" + b.id() + "\",\"resourceId\":\"" + res.id() + "\"}");
            audit.record(ctx, b.facilityId(), "BOOK_RESOURCE", b.id(), "Booked resource, booking " + b.id());
            remember(ctx, key, "booking|" + in, b.id());
            return b;
        });
    }

    public Booking cancel(TenantContext ctx, String id, String reason) {
        requireRole(ctx, BOOK_ROLES);
        return tx.execute(ctx, () -> {
            Booking before = repo.findBooking(ctx.tenantId(), id, true).orElseThrow(() -> new OperationsException(Kind.NOT_FOUND, "booking not found"));
            requireFacility(ctx, before.facilityId());
            Booking after = valid(() -> before.cancelled(reason, now()));
            if (!repo.saveBooking(ctx.tenantId(), before, after)) throw new OperationsException(Kind.VERSION_CONFLICT, "booking changed concurrently");
            events.publish(ctx, before.facilityId(), id, "booking", "hospital_operations.booking.cancelled", "{\"bookingId\":\"" + id + "\"}");
            return repo.findBooking(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Booking getBooking(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Booking b = repo.findBooking(ctx.tenantId(), id, false).orElseThrow(() -> new OperationsException(Kind.NOT_FOUND, "booking not found"));
            requireFacility(ctx, b.facilityId());
            return b;
        });
    }

    public Page<Booking> bookings(TenantContext ctx, String resourceId, String patientId, BookingStatus status, Instant from, Instant to, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.bookings(ctx.tenantId(), resourceId, patientId, status, from, to, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------
    private Resource loadResource(TenantContext ctx, String id, boolean forUpdate) {
        Resource r = repo.findResource(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new OperationsException(Kind.NOT_FOUND, "resource not found"));
        requireFacility(ctx, r.facilityId());
        return r;
    }

    private String replay(TenantContext ctx, String key, String material) {
        if (key == null || idempotency == null) return null;
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return null;
        if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new OperationsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return prior.get().resultId();
    }

    private void remember(TenantContext ctx, String key, String material, String resultId) {
        if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), resultId);
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (OperationsValidationException e) {
            throw new OperationsException(Kind.INVALID, e.getMessage());
        }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new OperationsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OperationsException(Kind.FORBIDDEN, "role not permitted");
    }
}
