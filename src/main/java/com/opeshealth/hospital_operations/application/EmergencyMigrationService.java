package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.domain.Emergency.*;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.opeshealth.platform.application.migration.Reconciliation.blank;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports legacy emergency broadcasts (localStorage {@code mobileemr_emergency_broadcast_history}, plus the active one {@code mobileemr_active_emergency_broadcast};
 * TypeScript EmergencyBroadcast) into the typed tables. Admin only, idempotent (existing ids skipped, never overwritten), validating, reconciled. The legacy records
 * have no facility: all take {@code facilityId} of the run. Delivery is always {@code queued} (the import never claims a delivery). The legacy ids ({@code EMG-...})
 * are kept. {@code initiated_by_actor} = {@code legacy-import}. Rejection reasons name fields only (no patient name or note text is echoed).
 */
public class EmergencyMigrationService {
    public static final String MODULE = "hospital_operations_emergency";
    public static final String LEGACY_ACTOR = "legacy-import";

    public record LegacyAck(String name, String role, String timestamp) {}
    public record LegacyItem(String id, String label, Boolean checked, String checkedBy, String checkedAt) {}
    public record LegacyBroadcast(String id, String codeType, String title, String location, String wardId, String patientName, String patientId, String initiatorName, String initiatorRole, String initiatedAt, String notes,
                                  String status, List<LegacyAck> acknowledgedBy, List<LegacyItem> checklist, String resolvedAt, String resolvedBy) {}
    public record LegacyExport(List<LegacyBroadcast> emergencyBroadcasts) {}

    private final TenantScopedTransactions tx;
    private final EmergencyRepository repo;
    private final PatientDirectory patients;
    private final OperationsEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public EmergencyMigrationService(TenantScopedTransactions tx, EmergencyRepository repo, PatientDirectory patients, OperationsEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new OperationsException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new OperationsException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new OperationsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyBroadcast> rows = nz(export == null ? null : export.emergencyBroadcasts());
        try {
            Reconciliation.checkSizes(rows);
        } catch (IllegalArgumentException e) {
            throw new OperationsException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Map<String, PatientSummary> cache = new HashMap<>();
            Map<String, Broadcast> seen = new HashMap<>();
            EntityRun er = new EntityRun("emergencyBroadcasts", rows.size());
            for (LegacyBroadcast lb : rows) {
                String id = lb == null ? null : lb.id();
                try {
                    Broadcast b = toBroadcast(ctx, facilityId, lb, cache);
                    Optional<Broadcast> existing = seen.containsKey(b.id()) ? Optional.of(seen.get(b.id())) : repo.find(ctx.tenantId(), b.id(), false);
                    if (existing.isPresent()) {
                        seen.putIfAbsent(b.id(), existing.get());
                        er.skip(identity(b), identity(existing.get()));
                        continue;
                    }
                    seen.put(b.id(), b);
                    if (dryRun) { er.imported(line(b), line(b)); continue; }
                    repo.insert(ctx.tenantId(), b);
                    er.imported(line(b), line(repo.find(ctx.tenantId(), b.id(), false).orElseThrow()));
                } catch (IllegalArgumentException | EmergencyValidationException e) {
                    er.reject(id, e.getMessage());
                } catch (RuntimeException e) {
                    er.reject(id, "record could not be imported");
                }
            }
            var all = List.of(er.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) events.publish(ctx, facilityId, runId, "migration_run", "hospital_operations.migration.completed", "{\"runId\":\"" + runId + "\",\"emergencyBroadcasts\":" + all.get(0).imported() + "}");
            return report;
        });
    }

    private Broadcast toBroadcast(TenantContext ctx, String facility, LegacyBroadcast lb, Map<String, PatientSummary> cache) {
        if (lb == null) throw new IllegalArgumentException("empty record");
        try { validId(lb.id()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("invalid id"); }
        if (blank(lb.codeType()) == null) throw new IllegalArgumentException("codeType is required");
        Code code;
        try { code = Code.fromDb(lb.codeType()); } catch (RuntimeException e) { throw new IllegalArgumentException("invalid codeType"); }
        if (blank(lb.status()) == null) throw new IllegalArgumentException("status is required");
        Status status;
        try { status = Status.fromDb(lb.status()); } catch (RuntimeException e) { throw new IllegalArgumentException("invalid status"); }
        Instant at = instant(lb.initiatedAt(), "initiatedAt", true);
        Instant resolvedAt = instant(lb.resolvedAt(), "resolvedAt", false);
        String patientId = blank(lb.patientId());
        if (patientId != null) {
            PatientSummary pt = cache.get(patientId);
            if (pt == null) {
                pt = patients.find(ctx, patientId).orElseThrow(() -> new IllegalArgumentException("unknown patient"));
                cache.put(patientId, pt);
            }
            if (pt.facilityId() != null && !facility.equals(pt.facilityId())) throw new IllegalArgumentException("patient is registered in another facility");
        }
        List<Ack> acks = new ArrayList<>();
        for (LegacyAck a : nz(lb.acknowledgedBy())) {
            if (a == null || blank(a.name()) == null) throw new IllegalArgumentException("acknowledgedBy.name is required");
            acks.add(new Ack(a.name(), a.role() == null ? "" : a.role(), instant(a.timestamp(), "acknowledgedBy.timestamp", true)));
        }
        List<ChecklistItem> items = new ArrayList<>();
        for (LegacyItem c : nz(lb.checklist())) {
            if (c == null || blank(c.id()) == null || blank(c.label()) == null) throw new IllegalArgumentException("checklist id and label are required");
            boolean checked = Boolean.TRUE.equals(c.checked());
            Instant ca = instant(c.checkedAt(), "checklist.checkedAt", false);
            if (!checked && (c.checkedBy() != null || ca != null)) throw new IllegalArgumentException("checklist item is unchecked but carries checkedBy/checkedAt");
            items.add(new ChecklistItem(c.id(), c.label(), checked, c.checkedBy(), ca));
        }
        return new Broadcast(lb.id(), facility, code, lb.title(), lb.location(), blank(lb.wardId()), patientId, blank(lb.patientName()), lb.initiatorName(), lb.initiatorRole(), LEGACY_ACTOR, at, blank(lb.notes()),
                status, acks, items, resolvedAt, blank(lb.resolvedBy()), Delivery.QUEUED, 1);
    }

    private static Instant instant(String s, String field, boolean required) {
        if (blank(s) == null) {
            if (required) throw new IllegalArgumentException(field + " is required");
            return null;
        }
        try { return Instant.parse(s).truncatedTo(ChronoUnit.MICROS); } catch (RuntimeException e) { throw new IllegalArgumentException("invalid " + field); }
    }

    // ---- canonical lines ----------------------------------------------------------------------------------------------------
    static String line(Broadcast b) {
        StringBuilder sb = new StringBuilder(String.join("|", "EMG", b.id(), n(b.facilityId()), b.codeType().db(), b.title(), b.location(), n(b.wardId()), n(b.patientId()), n(b.patientName()), b.initiatorName(), b.initiatorRole(),
                String.valueOf(b.initiatedAt().toEpochMilli()), n(b.notes()), b.status().db(), n(b.resolvedAt() == null ? null : b.resolvedAt().toEpochMilli()), n(b.resolvedBy()), b.delivery().db()));
        b.acknowledgedBy().stream().sorted(java.util.Comparator.comparing(Ack::name)).forEach(a -> sb.append("|A:").append(a.name()).append('~').append(a.role()).append('~').append(a.at().toEpochMilli()));
        b.checklist().forEach(c -> sb.append("|C:").append(c.id()).append('~').append(c.label()).append('~').append(c.checked()).append('~').append(n(c.checkedBy())).append('~').append(n(c.checkedAt() == null ? null : c.checkedAt().toEpochMilli())));
        return sb.toString();
    }

    static String identity(Broadcast b) { return String.join("|", "EMG-ID", b.id()); }
}
