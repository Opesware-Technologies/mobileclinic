package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.domain.Operations.*;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.opeshealth.platform.application.migration.Reconciliation.blank;
import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports legacy hospital resources and bookings ({@code state.resources}, {@code state.resourceBookings}). Admin only; idempotent (existing ids skipped);
 * reconciled through {@link Reconciliation}. Legacy ids are kept. The legacy engine let a booking end before it started and double-booked freely: such bookings
 * are REJECTED (end must be after start; a non-cancelled booking that overlaps an already accepted or existing non-cancelled booking of the same resource is
 * rejected with the clash, in the order the export lists them, so the earlier record wins). A cancelled legacy booking had no reason recorded; the database
 * requires one, so it is stored with the explicit text {@link #LEGACY_CANCEL_REASON}. A referenced patient must exist; the facility of every record is the
 * request facility.
 */
public class OperationsMigrationService {
    public static final String MODULE = "hospital_operations";
    public static final String LEGACY_ACTOR = "legacy-import";
    public static final String LEGACY_CANCEL_REASON = "cancelled in the legacy system (reason not recorded)";

    public record LegacyResource(String id, String name, String category, String description, String status, String location) {}
    public record LegacyBooking(String id, String resourceId, String purpose, String patientId, String startTime, String endTime, String bookedBy, String status) {}
    public record LegacyExport(List<LegacyResource> resources, List<LegacyBooking> bookings) {}

    private final TenantScopedTransactions tx;
    private final OperationsRepository repo;
    private final PatientDirectory patients;
    private final OperationsEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public OperationsMigrationService(TenantScopedTransactions tx, OperationsRepository repo, PatientDirectory patients, OperationsEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new OperationsException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new OperationsException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new OperationsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyResource> ress = nz(export == null ? null : export.resources());
        List<LegacyBooking> books = nz(export == null ? null : export.bookings());
        try {
            Reconciliation.checkSizes(ress, books);
        } catch (IllegalArgumentException e) {
            throw new OperationsException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Map<String, Resource> accepted = new HashMap<>();
            Map<String, List<Booking>> acceptedBookings = new HashMap<>();   // active (non-cancelled) bookings accepted in this run, per resource
            Set<String> names = new HashSet<>();

            EntityRun re = new EntityRun("resources", ress.size());
            for (LegacyResource lr : ress) {
                String id = lr == null ? null : lr.id();
                try {
                    Resource r = toResource(facilityId, lr, now);
                    Optional<Resource> existing = accepted.containsKey(r.id()) ? Optional.of(accepted.get(r.id())) : repo.findResource(ctx.tenantId(), r.id(), false);
                    if (existing.isPresent()) {
                        accepted.putIfAbsent(r.id(), existing.get());
                        re.skip(identity(r), identity(existing.get()));
                        continue;
                    }
                    if (!names.add(r.name().toLowerCase()) || repo.resourceNameExists(ctx.tenantId(), facilityId, r.name())) { re.reject(id, "a resource with this name already exists"); continue; }
                    accepted.put(r.id(), r);
                    if (dryRun) { re.imported(line(r), line(r)); continue; }
                    repo.insertResource(ctx.tenantId(), r);
                    re.imported(line(r), line(repo.findResource(ctx.tenantId(), r.id(), false).orElseThrow()));
                } catch (RuntimeException e) {
                    re.reject(id, e.getMessage());
                }
            }

            EntityRun be = new EntityRun("resourceBookings", books.size());
            Set<String> acceptedIds = new HashSet<>();
            for (LegacyBooking lb : books) {
                String id = lb == null ? null : lb.id();
                try {
                    Booking b = toBooking(ctx, facilityId, lb, accepted, now);
                    Optional<Booking> existing = acceptedIds.contains(b.id()) ? Optional.of(b) : repo.findBooking(ctx.tenantId(), b.id(), false);
                    if (existing.isPresent()) {
                        acceptedIds.add(b.id());
                        be.skip(identity(b), identity(existing.get()));
                        continue;
                    }
                    if (b.status() != BookingStatus.CANCELLED) {
                        for (Booking other : acceptedBookings.getOrDefault(b.resourceId(), List.of())) {
                            if (other.overlaps(b.startTime(), b.endTime())) throw new IllegalArgumentException("overlaps booking " + other.id() + " of the same resource");
                        }
                        var clash = repo.overlapping(ctx.tenantId(), b.resourceId(), b.startTime(), b.endTime());
                        if (!clash.isEmpty()) throw new IllegalArgumentException("overlaps existing booking " + clash.get(0).id() + " of the same resource");
                        acceptedBookings.computeIfAbsent(b.resourceId(), k -> new ArrayList<>()).add(b);
                    }
                    acceptedIds.add(b.id());
                    if (dryRun) { be.imported(line(b), line(b)); continue; }
                    repo.insertBooking(ctx.tenantId(), b);
                    be.imported(line(b), line(repo.findBooking(ctx.tenantId(), b.id(), false).orElseThrow()));
                } catch (RuntimeException e) {
                    be.reject(id, e.getMessage());
                }
            }
            var all = List.of(re.finish(), be.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "hospital_operations.migration.completed",
                        "{\"runId\":\"" + runId + "\",\"resources\":" + all.get(0).imported() + ",\"bookings\":" + all.get(1).imported() + "}");
            }
            return report;
        });
    }

    private Resource toResource(String facility, LegacyResource lr, Instant now) {
        if (lr == null) throw new IllegalArgumentException("empty record");
        validId(lr.id());
        required(lr.name(), "name"); required(lr.category(), "category"); required(lr.status(), "status");
        len(lr.name(), 200, "name"); len(lr.location(), 200, "location");
        try {
            return new Resource(lr.id(), facility, lr.name().trim(), Category.fromDb(lr.category()), lr.description(), ResourceStatus.fromDb(lr.status()), lr.location(), LEGACY_ACTOR, now, 1);
        } catch (OperationsValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private Booking toBooking(TenantContext ctx, String facility, LegacyBooking lb, Map<String, Resource> resources, Instant now) {
        if (lb == null) throw new IllegalArgumentException("empty record");
        validId(lb.id());
        required(lb.resourceId(), "resourceId"); required(lb.purpose(), "purpose"); required(lb.status(), "status");
        len(lb.purpose(), 500, "purpose");
        Resource res = resources.get(lb.resourceId());
        if (res == null) res = repo.findResource(ctx.tenantId(), lb.resourceId(), false).orElseThrow(() -> new IllegalArgumentException("unknown resource " + lb.resourceId()));
        if (res.facilityId() != null && !res.facilityId().equals(facility)) throw new IllegalArgumentException("resource " + lb.resourceId() + " belongs to another facility");
        if (blank(lb.patientId()) != null && patients.find(ctx, lb.patientId()).isEmpty()) throw new IllegalArgumentException("unknown patient " + lb.patientId());
        BookingStatus status = BookingStatus.fromDb(lb.status());
        try {
            return new Booking(lb.id(), res.facilityId(), res.id(), lb.purpose().trim(), blank(lb.patientId()), instant(lb.startTime(), "startTime"), instant(lb.endTime(), "endTime"),
                    LEGACY_ACTOR + ":" + n(blank(lb.bookedBy())), status, status == BookingStatus.CANCELLED ? LEGACY_CANCEL_REASON : null, now, 1);
        } catch (OperationsValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private static Instant instant(String s, String field) {
        if (s == null || s.isBlank()) throw new IllegalArgumentException(field + " is required");
        try {
            return (s.endsWith("Z") || s.matches(".*[+-]\\d{2}:\\d{2}$") ? OffsetDateTime.parse(s).toInstant() : Instant.parse(s + "Z")).truncatedTo(ChronoUnit.MICROS);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field + " (ISO-8601)");
        }
    }

    static String line(Resource r) { return String.join("|", "RES", r.id(), r.name(), r.category().db(), r.description(), r.status().db(), r.location()); }

    /** Skipped resources compare identity only: status and details change through the API after the import. */
    static String identity(Resource r) { return String.join("|", "RES-ID", r.id(), r.name(), r.category().db()); }

    static String line(Booking b) {
        return String.join("|", "BKG", b.id(), b.resourceId(), b.purpose(), n(b.patientId()), String.valueOf(b.startTime().toEpochMilli()), String.valueOf(b.endTime().toEpochMilli()), b.bookedByActor(), b.status().db(), n(b.cancelReason()));
    }

    static String identity(Booking b) { return String.join("|", "BKG-ID", b.id(), b.resourceId(), String.valueOf(b.startTime().toEpochMilli()), String.valueOf(b.endTime().toEpochMilli())); }
}
