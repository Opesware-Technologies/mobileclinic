package com.opeshealth.specialties.application;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.domain.Programs.ProgramValidationException;
import com.opeshealth.specialties.domain.TbDots;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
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
 * Imports the legacy TB DOTS list (localStorage {@code mobileemr_tb_dots_v1}, TypeScript TbDotsRecord) into {@code specialties.tb_dots_record}. Admin only,
 * idempotent (existing ids skipped, never overwritten), validating, reconciled; one migration run report is the audit trail (the TypeScript wrote none for TB).
 * Legacy records carry no enrolment timestamp or user: {@code enrolled_at} = import time, {@code enrolled_by_actor} = {@code legacy-import}. Rejection reasons name fields only.
 */
public class TbDotsMigrationService {
    public static final String MODULE = "specialties-tb";
    public static final String LEGACY_ACTOR = "legacy-import";

    public record LegacyTb(String id, String patientId, String enrollmentDate, String phase, String geneXpertStatus, Double adherencePct, String status) {}
    public record LegacyExport(List<LegacyTb> tbRecords) {}

    private final TenantScopedTransactions tx;
    private final TbDotsRepository repo;
    private final PatientDirectory patients;
    private final SpecialtiesEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public TbDotsMigrationService(TenantScopedTransactions tx, TbDotsRepository repo, PatientDirectory patients, SpecialtiesEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new SpecialtiesException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new SpecialtiesException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new SpecialtiesException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyTb> rows = nz(export == null ? null : export.tbRecords());
        try {
            Reconciliation.checkSizes(rows);
        } catch (IllegalArgumentException e) {
            throw new SpecialtiesException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Map<String, PatientSummary> cache = new HashMap<>();
            Map<String, TbDots.Record> seen = new HashMap<>();
            EntityRun er = new EntityRun("tbRecords", rows.size());
            for (LegacyTb lt : rows) {
                String id = lt == null ? null : lt.id();
                try {
                    TbDots.Record r = toRecord(ctx, facilityId, lt, now, cache);
                    Optional<TbDots.Record> existing = seen.containsKey(r.id()) ? Optional.of(seen.get(r.id())) : repo.find(ctx.tenantId(), r.id());
                    if (existing.isPresent()) {
                        if (!existing.get().patientId().equals(r.patientId())) { er.reject(id, "id already exists for another patient"); continue; }
                        seen.putIfAbsent(r.id(), existing.get());
                        er.skip(identity(r), identity(existing.get()));
                        continue;
                    }
                    seen.put(r.id(), r);
                    if (dryRun) { er.imported(line(r), line(r)); continue; }
                    repo.insert(ctx.tenantId(), r);
                    er.imported(line(r), line(repo.find(ctx.tenantId(), r.id()).orElseThrow()));
                } catch (RuntimeException e) {
                    er.reject(id, e instanceof IllegalArgumentException || e instanceof ProgramValidationException ? e.getMessage() : "record could not be imported");
                }
            }
            var all = List.of(er.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) events.publish(ctx, facilityId, runId, "migration_run", "specialties.migration.completed", "{\"runId\":\"" + runId + "\",\"tbRecords\":" + all.get(0).imported() + "}");
            return report;
        });
    }

    private TbDots.Record toRecord(TenantContext ctx, String facility, LegacyTb lt, Instant now, Map<String, PatientSummary> cache) {
        if (lt == null) throw new IllegalArgumentException("empty record");
        try { validId(lt.id()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("invalid id"); }
        if (blank(lt.patientId()) == null) throw new IllegalArgumentException("patientId is required");
        PatientSummary pt = cache.get(lt.patientId());
        if (pt == null) {
            pt = patients.find(ctx, lt.patientId()).orElseThrow(() -> new IllegalArgumentException("unknown patient"));
            cache.put(lt.patientId(), pt);
        }
        if (!facility.equals(pt.facilityId())) throw new IllegalArgumentException("patient is registered in another facility");
        if (blank(lt.enrollmentDate()) == null) throw new IllegalArgumentException("enrollmentDate is required");
        LocalDate date;
        try {
            date = LocalDate.parse(lt.enrollmentDate().length() > 10 ? lt.enrollmentDate().substring(0, 10) : lt.enrollmentDate());
            if (lt.enrollmentDate().length() > 10) Instant.parse(lt.enrollmentDate());
        } catch (RuntimeException e) { throw new IllegalArgumentException("invalid enrollmentDate"); }
        if (blank(lt.phase()) == null) throw new IllegalArgumentException("phase is required");
        if (blank(lt.geneXpertStatus()) == null) throw new IllegalArgumentException("geneXpertStatus is required");
        if (blank(lt.status()) == null) throw new IllegalArgumentException("status is required");
        TbDots.Phase phase = TbDots.Phase.fromWire(lt.phase());
        TbDots.GeneXpert gx = TbDots.GeneXpert.fromWire(lt.geneXpertStatus());
        TbDots.Status status;
        try { status = TbDots.Status.fromDb(lt.status()); } catch (RuntimeException e) { throw new IllegalArgumentException("invalid status"); }
        Double a = lt.adherencePct();
        if (a == null) throw new IllegalArgumentException("adherencePct is required");
        if (a.isNaN() || a.isInfinite() || a != Math.rint(a) || a < 0 || a > 100) throw new IllegalArgumentException("adherencePct must be a whole number between 0 and 100");
        return new TbDots.Record(lt.id(), pt.facilityId(), pt.id(), date, phase, gx, a.intValue(), status, LEGACY_ACTOR, now, 1);
    }

    static String line(TbDots.Record r) {
        return String.join("|", "TB", r.id(), n(r.facilityId()), r.patientId(), r.enrollmentDate().toString(), r.phase().wire(), r.geneXpert().wire(), String.valueOf(r.adherencePct()), r.status().db(),
                r.enrolledByActor(), String.valueOf(r.enrolledAt().toEpochMilli()));
    }

    static String identity(TbDots.Record r) { return String.join("|", "TB-ID", r.id(), r.patientId()); }
}
