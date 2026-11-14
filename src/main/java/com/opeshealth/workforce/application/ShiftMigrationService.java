package com.opeshealth.workforce.application;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.Shifts.Shift;
import com.opeshealth.workforce.domain.Shifts.ShiftStatus;
import com.opeshealth.workforce.domain.Shifts.ShiftValidationException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports the legacy staff roster ({@code state.staffShifts}, TypeScript {@code StaffShift}). Admin only; one tenant-scoped transaction; idempotent (an existing id
 * is skipped, never overwritten); validating; reconciled through {@link Reconciliation}; a dry run walks exactly the same checks as a real run.
 *
 * <p>The live rules are applied, not relaxed: {@code endTime} must be after {@code startTime}, and a person cannot hold two overlapping non-absent shifts (an
 * absent shift frees its slot, exactly as the database exclusion constraint says). Overlap is checked against the database AND against the shifts already
 * accepted from the same file, so the importer never trips the constraint. The legacy status is kept as it is (scheduled, active, completed, absent; anything else
 * is rejected, a missing status too: nothing is defaulted). The legacy shift has no facility, creator or creation time: every shift goes to the run's facility,
 * {@code created_by_actor} is {@value #LEGACY_ACTOR} and {@code created_at} is the run time. No domain event is raised per record.
 */
public class ShiftMigrationService {
    public static final String MODULE = "workforce";
    public static final String LEGACY_ACTOR = "legacy-import";
    public static final String OVERLAP = "the person already has a shift overlapping this period";

    public record LegacyShift(String id, String userId, String userName, String startTime, String endTime, String role, String assignedArea, String status) {}
    /** The part of the legacy DatabaseState this importer reads ({@code staffShifts}); every other key is ignored. */
    public record LegacyExport(List<LegacyShift> staffShifts) {}

    private final TenantScopedTransactions tx;
    private final WorkforceRepository repo;
    private final WorkforceEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public ShiftMigrationService(TenantScopedTransactions tx, WorkforceRepository repo, WorkforceEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new WorkforceException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new WorkforceException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new WorkforceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyShift> src = nz(export == null ? null : export.staffShifts());
        try {
            Reconciliation.checkSizes(src);
        } catch (IllegalArgumentException e) {
            throw new WorkforceException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            EntityRun er = new EntityRun("staffShifts", src.size());
            Set<String> ids = new HashSet<>();
            List<Shift> accepted = new ArrayList<>();
            for (LegacyShift ls : src) {
                String id = ls == null ? null : ls.id();
                try {
                    Shift s = toShift(ls, facilityId, now);
                    if (ids.contains(s.id())) { er.skip(identity(s), identity(s)); continue; }
                    Optional<Shift> existing = repo.findShift(ctx.tenantId(), s.id(), false);
                    if (existing.isPresent()) { ids.add(s.id()); er.skip(identity(s), identity(existing.get())); continue; }
                    if (s.status() != ShiftStatus.ABSENT) {
                        boolean inFile = accepted.stream().anyMatch(o -> o.status() != ShiftStatus.ABSENT && o.userId().equals(s.userId())
                                && o.startTime().isBefore(s.endTime()) && s.startTime().isBefore(o.endTime()));
                        if (inFile || repo.overlappingShiftExists(ctx.tenantId(), s.userId(), s.startTime(), s.endTime())) { er.reject(id, OVERLAP); continue; }
                    }
                    ids.add(s.id());
                    accepted.add(s);
                    if (dryRun) { er.imported(line(s), line(s)); continue; }
                    repo.insertShift(ctx.tenantId(), s);
                    er.imported(line(s), line(repo.findShift(ctx.tenantId(), s.id(), false).orElseThrow()));
                } catch (IllegalArgumentException | ShiftValidationException e) {
                    er.reject(id, e.getMessage());
                }
            }
            var all = List.of(er.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "workforce.migration.completed", "{\"runId\":\"" + runId + "\",\"staffShifts\":" + all.get(0).imported() + "}");
            }
            return report;
        });
    }

    private static Shift toShift(LegacyShift ls, String facility, Instant now) {
        if (ls == null) throw new IllegalArgumentException("empty record");
        validId(ls.id());
        len(ls.userId(), 120, "userId"); len(ls.userName(), 200, "userName"); len(ls.role(), 120, "role"); len(ls.assignedArea(), 120, "assignedArea");
        if (ls.status() == null || ls.status().isBlank()) throw new IllegalArgumentException("status is required");
        ShiftStatus status;
        try {
            status = ShiftStatus.fromDb(ls.status().trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid status '" + ls.status() + "'");
        }
        return new Shift(ls.id(), facility, ls.userId(), ls.userName(), instant(ls.startTime(), "startTime"), instant(ls.endTime(), "endTime"), ls.role(), ls.assignedArea(), status, LEGACY_ACTOR, now, 1);
    }

    private static Instant instant(String s, String field) {
        if (s == null || s.isBlank()) throw new IllegalArgumentException(field + " is required");
        try {
            return Instant.parse(s.trim()).truncatedTo(ChronoUnit.MICROS);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    static String line(Shift s) {
        return String.join("|", "SHIFT", s.id(), s.facilityId(), s.userId(), s.userName(), s.startTime().toString(), s.endTime().toString(), s.role(), s.assignedArea(), s.status().db(), s.createdByActor());
    }

    /** Skipped shifts compare identity only: the status legitimately moves after the import (start, complete, absent). */
    static String identity(Shift s) { return String.join("|", "SHIFT-ID", s.id(), s.userId(), s.startTime().toString(), s.endTime().toString()); }
}
