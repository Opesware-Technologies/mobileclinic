package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.outpatient_clinical.domain.RemoteConsult;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.opeshealth.platform.application.migration.Reconciliation.blank;
import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports the legacy TypeScript {@code state.remoteConsults} ({@code RemoteConsultRequest}) into {@code outpatient_clinical.remote_consult} (D80, D211).
 * Same contract as {@link OutpatientMigrationService}: admin only, facility required and within the caller's scope, one tenant-scoped transaction, per-record
 * rejection with a reason, existing ids skipped and never overwritten (a repeated id in the file is skipped; the same id for another patient is rejected),
 * dry run walks the same checks and writes nothing, order-independent checksum against the read-back, one {@code platform.migration_run} row per run.
 *
 * <p>Mapping is field by field; nothing is invented. Status, priority and timestamps are the legacy values (status vocabulary exactly as TypeScript; any status
 * may follow any other, so a completed request without completedAt, or a non-completed one carrying an earlier completedAt, is kept as it was). Patients are
 * resolved only through {@link PatientDirectory} and must be registered in the run's facility. The stored requestingClinician is the legacy display value; the
 * server actor column ({@code created_by}) is {@value OutpatientMigrationService#LEGACY_ACTOR}. clinicNumber falls back to the patient record (as the live path
 * does, D80). followUpId is not part of the legacy type; when an export carries one it must name an existing follow-up of the same patient.
 */
public class RemoteConsultMigrationService {
    public static final String MODULE = "outpatient_clinical";
    public static final String ENTITY = "remoteConsults";

    /** Field names as in src/types/index.ts; durationMinutes is Double so a fractional value is a per-record rejection, not a failed request. */
    public record LegacyRemoteConsult(String id, String patientId, String patientName, String clinicNumber, String requestingClinician, String consultantName, String priority,
                                      String requestedAt, String status, String reason, String meetingUrl, String consultationType, Double durationMinutes,
                                      String consultationNotes, String completedAt, String followUpId) {}
    /** The part of the legacy DatabaseState this importer reads; every other key is ignored. */
    public record LegacyExport(List<LegacyRemoteConsult> remoteConsults) {}

    private final TenantScopedTransactions tx;
    private final ConsultRepository consults;
    private final OutpatientRepository outpatient;
    private final PatientDirectory patients;
    private final OutpatientEvents events;
    private final MigrationRuns runs;

    public RemoteConsultMigrationService(TenantScopedTransactions tx, ConsultRepository consults, OutpatientRepository outpatient, PatientDirectory patients, OutpatientEvents events,
                                         MigrationRuns runs) {
        this.tx = tx; this.consults = consults; this.outpatient = outpatient; this.patients = patients; this.events = events; this.runs = runs;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new OutpatientException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyRemoteConsult> src = nz(export == null ? null : export.remoteConsults());
        try {
            Reconciliation.checkSizes(src);
        } catch (IllegalArgumentException e) {
            throw new OutpatientException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            List<Reconciliation.EntityReport> all = List.of(importAll(ctx, facilityId, dryRun, src));
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "outpatient_clinical.remote_consult_migration.completed",
                        "{\"runId\":\"" + runId + "\",\"remoteConsults\":" + all.get(0).imported() + "}");
            }
            return report;
        });
    }

    private Reconciliation.EntityReport importAll(TenantContext ctx, String facility, boolean dryRun, List<LegacyRemoteConsult> src) {
        EntityRun er = new EntityRun(ENTITY, src.size());
        Map<String, Optional<PatientSummary>> cache = new HashMap<>();
        Map<String, RemoteConsult> accepted = new HashMap<>();
        for (LegacyRemoteConsult lc : src) {
            String id = lc == null ? null : lc.id();
            try {
                RemoteConsult c = toConsult(ctx, facility, cache, lc);
                Optional<RemoteConsult> existing = accepted.containsKey(c.id()) ? Optional.of(accepted.get(c.id())) : consults.find(ctx.tenantId(), c.id());
                if (existing.isPresent()) {
                    if (!existing.get().patientId().equals(c.patientId())) { er.reject(id, "id already exists for another patient"); continue; }
                    accepted.put(c.id(), existing.get());
                    er.skip(identity(c), identity(existing.get()));
                    continue;
                }
                accepted.put(c.id(), c);
                if (dryRun) { er.imported(line(c), line(c)); continue; }
                consults.insert(ctx.tenantId(), c, OutpatientMigrationService.LEGACY_ACTOR);
                er.imported(line(c), line(consults.find(ctx.tenantId(), c.id()).orElseThrow()));
            } catch (RuntimeException e) {
                er.reject(id, e.getMessage());
            }
        }
        return er.finish();
    }

    private RemoteConsult toConsult(TenantContext ctx, String facility, Map<String, Optional<PatientSummary>> cache, LegacyRemoteConsult lc) {
        if (lc == null) throw new IllegalArgumentException("empty record");
        validId(lc.id());
        if (lc.patientId() == null || lc.patientId().isBlank()) throw new IllegalArgumentException("patientId is required");
        PatientSummary pt = cache.computeIfAbsent(lc.patientId(), p -> patients.find(ctx, p)).orElseThrow(() -> new IllegalArgumentException("unknown patient " + lc.patientId()));
        if (!facility.equals(pt.facilityId())) throw new IllegalArgumentException("patient " + lc.patientId() + " is registered in another facility");
        required(lc.patientName(), "patientName"); required(lc.requestingClinician(), "requestingClinician"); required(lc.reason(), "reason");
        required(lc.priority(), "priority"); required(lc.status(), "status");
        len(lc.patientName(), 200, "patientName"); len(lc.clinicNumber(), 40, "clinicNumber"); len(lc.requestingClinician(), 200, "requestingClinician");
        len(lc.consultantName(), 200, "consultantName"); len(lc.reason(), 600, "reason"); len(lc.meetingUrl(), 500, "meetingUrl"); len(lc.consultationNotes(), 4000, "consultationNotes");
        RemoteConsult.Priority priority = RemoteConsult.Priority.fromDb(lc.priority());
        RemoteConsult.Status status = RemoteConsult.Status.fromDb(lc.status());
        RemoteConsult.Type type = blank(lc.consultationType()) == null ? null : RemoteConsult.Type.fromDb(lc.consultationType());
        Integer duration = null;
        if (lc.durationMinutes() != null) {
            double d = lc.durationMinutes();
            if (Double.isNaN(d) || Double.isInfinite(d) || d != Math.rint(d) || d > Integer.MAX_VALUE) throw new IllegalArgumentException("durationMinutes must be a whole number");
            if (d <= 0) throw new IllegalArgumentException("durationMinutes must be positive");
            duration = (int) d;
        }
        Instant requestedAt = instant(lc.requestedAt(), "requestedAt");
        Instant completedAt = blank(lc.completedAt()) == null ? null : instant(lc.completedAt(), "completedAt");
        String followUpId = blank(lc.followUpId());
        if (followUpId != null) {
            String owner = outpatient.findFollowUp(ctx.tenantId(), followUpId).map(FollowUp::patientId).orElseThrow(() -> new IllegalArgumentException("unknown follow-up " + followUpId));
            if (!owner.equals(pt.id())) throw new IllegalArgumentException("the follow-up belongs to another patient");
        }
        String clinic = blank(lc.clinicNumber()) == null ? pt.clinicNumber() : lc.clinicNumber();
        return new RemoteConsult(lc.id(), pt.facilityId(), pt.id(), lc.patientName(), clinic, lc.requestingClinician(), blank(lc.consultantName()), priority, status, lc.reason(),
                blank(lc.meetingUrl()), type, duration, blank(lc.consultationNotes()), followUpId, requestedAt, completedAt, 1);
    }

    private static Instant instant(String s, String field) {
        if (s == null || s.isBlank()) throw new IllegalArgumentException(field + " is required");
        try {
            return Instant.parse(s).truncatedTo(ChronoUnit.MICROS);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    private static String ms(Instant i) { return i == null ? "" : String.valueOf(i.toEpochMilli()); }

    /** Skipped requests compare identity only: status, notes, duration and completedAt legitimately move after the import. */
    static String identity(RemoteConsult c) {
        return String.join("|", "RC-ID", c.id(), c.patientId(), c.priority().db(), c.reason(), ms(c.requestedAt()));
    }

    static String line(RemoteConsult c) {
        return String.join("|", "RC", c.id(), c.facilityId(), c.patientId(), c.patientName(), n(c.clinicNumber()), c.requestingClinician(), n(c.consultantName()), c.priority().db(),
                c.status().db(), c.reason(), n(c.meetingUrl()), c.consultationType() == null ? "" : c.consultationType().db(), n(c.durationMinutes()), n(c.consultationNotes()),
                n(c.followUpId()), ms(c.requestedAt()), ms(c.completedAt()));
    }
}
