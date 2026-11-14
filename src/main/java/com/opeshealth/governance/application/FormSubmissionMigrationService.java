package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.domain.Forms;
import com.opeshealth.governance.domain.Forms.Submission;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports the legacy sealed form submissions ({@code state.formSubmissions}, TypeScript {@code FormSubmissionRecord}). Admin only; one tenant-scoped transaction;
 * idempotent (an existing id is skipped, never overwritten); validating (a bad record is rejected with a reason and never aborts the run); reconciled through
 * {@link Reconciliation}; a dry run walks exactly the same checks as a real run.
 *
 * <p>A submission is a SEALED record. The seal is re-computed with the server algorithm ({@link Forms#seal}) over the legacy form code, locked version, patient id,
 * submitter, submission time and values; a record whose legacy {@code verificationHash} differs is rejected with {@value #SEAL_MISMATCH}. A record is never re-sealed
 * or repaired. Because the seal binds the submitter, the legacy {@code submittedBy} is both the sealed actor and the stored {@code submitted_by_actor} (so the
 * stored row stays verifiable); it is not replaced with {@value #LEGACY_ACTOR}. The locked form version must exist in this tenant with the same form code, the
 * values must pass that version's field rules, and the patient is resolved ONLY through {@link PatientDirectory} and must belong to the run's facility. No domain
 * event is raised per record.
 */
public class FormSubmissionMigrationService {
    public static final String MODULE = "governance";
    public static final String LEGACY_ACTOR = "legacy-import";
    public static final String SEAL_MISMATCH = "seal mismatch";

    public record LegacySubmission(String id, String formId, String formCode, String formTitle, Integer lockedVersion, String lockedVersionLabel, String patientId, String patientName,
                                   String submittedBy, String submittedAt, Map<String, Object> values, String verificationHash) {}
    /** The part of the legacy DatabaseState this importer reads ({@code formSubmissions}); every other key is ignored. */
    public record LegacyExport(List<LegacySubmission> formSubmissions) {}

    private final TenantScopedTransactions tx;
    private final GovernanceRepository repo;
    private final PatientDirectory patients;
    private final GovernanceEvents events;
    private final MigrationRuns runs;

    public FormSubmissionMigrationService(TenantScopedTransactions tx, GovernanceRepository repo, PatientDirectory patients, GovernanceEvents events, MigrationRuns runs) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.runs = runs;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new GovernanceException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new GovernanceException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new GovernanceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacySubmission> src = nz(export == null ? null : export.formSubmissions());
        try {
            Reconciliation.checkSizes(src);
        } catch (IllegalArgumentException e) {
            throw new GovernanceException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            EntityRun er = new EntityRun("formSubmissions", src.size());
            Set<String> ids = new HashSet<>();
            Map<String, Optional<PatientSummary>> patientCache = new HashMap<>();
            for (LegacySubmission ls : src) {
                String id = ls == null ? null : ls.id();
                try {
                    if (ls == null) throw new IllegalArgumentException("empty record");
                    validId(ls.id());
                    if (ids.contains(ls.id())) { er.skip(identity(ls.id(), ls.verificationHash()), identity(ls.id(), ls.verificationHash())); continue; }
                    Optional<Submission> existing = repo.findSubmission(ctx.tenantId(), ls.id());
                    if (existing.isPresent()) { ids.add(ls.id()); er.skip(identity(ls.id(), ls.verificationHash()), identity(existing.get().id(), existing.get().verificationHash())); continue; }
                    Submission s = toSubmission(ctx, ls, facilityId, patientCache);
                    ids.add(s.id());
                    if (dryRun) { er.imported(line(s), line(s)); continue; }
                    repo.insertSubmission(ctx.tenantId(), s);
                    Submission back = repo.findSubmission(ctx.tenantId(), s.id()).orElseThrow();
                    er.imported(line(s), line(resealed(back)));
                } catch (GovernanceException | IllegalArgumentException | Forms.FormValidationException e) {
                    er.reject(id, e.getMessage());
                }
            }
            var all = List.of(er.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "governance.migration.completed", "{\"runId\":\"" + runId + "\",\"formSubmissions\":" + all.get(0).imported() + "}");
            }
            return report;
        });
    }

    private Submission toSubmission(TenantContext ctx, LegacySubmission ls, String facility, Map<String, Optional<PatientSummary>> cache) {
        required(ls.formId(), "formId"); required(ls.formCode(), "formCode"); required(ls.formTitle(), "formTitle"); required(ls.lockedVersionLabel(), "lockedVersionLabel");
        required(ls.patientId(), "patientId"); required(ls.patientName(), "patientName"); required(ls.submittedBy(), "submittedBy"); required(ls.verificationHash(), "verificationHash");
        if (ls.lockedVersion() == null) throw new IllegalArgumentException("lockedVersion is required");
        if (ls.values() == null) throw new IllegalArgumentException("values is required");
        len(ls.formTitle(), 300, "formTitle"); len(ls.lockedVersionLabel(), 20, "lockedVersionLabel"); len(ls.patientName(), 200, "patientName"); len(ls.submittedBy(), 120, "submittedBy");
        len(ls.verificationHash(), 80, "verificationHash");
        Instant at = instant(ls.submittedAt());
        Forms.Template form = repo.findForm(ctx.tenantId(), ls.formId(), false).orElseThrow(() -> new IllegalArgumentException("unknown form " + ls.formId()));
        if (!form.formCode().equals(ls.formCode())) throw new IllegalArgumentException("formCode does not match form " + ls.formId());
        Forms.Version v = repo.findFormVersion(ctx.tenantId(), ls.formId(), ls.lockedVersion()).orElseThrow(() -> new IllegalArgumentException("unknown version " + ls.lockedVersion() + " of form " + ls.formId()));
        if (!v.versionLabel().equals(ls.lockedVersionLabel())) throw new IllegalArgumentException("lockedVersionLabel does not match version " + ls.lockedVersion());
        Forms.validate(v, ls.values());
        PatientSummary pt = cache.computeIfAbsent(ls.patientId(), pid -> patients.find(ctx, pid)).orElseThrow(() -> new IllegalArgumentException("unknown patient " + ls.patientId()));
        if (!facility.equals(pt.facilityId())) throw new IllegalArgumentException("patient " + ls.patientId() + " is registered in another facility");
        String seal = Forms.seal(ls.formCode(), ls.lockedVersion(), ls.patientId(), ls.submittedBy(), at, ls.values());
        if (!seal.equals(ls.verificationHash())) throw new IllegalArgumentException(SEAL_MISMATCH);
        return new Submission(ls.id(), facility, ls.formId(), ls.formCode(), ls.formTitle(), ls.lockedVersion(), ls.lockedVersionLabel(), ls.patientId(), ls.patientName(), ls.submittedBy(), at, ls.values(), ls.verificationHash());
    }

    /** The seal must be reproducible from the stored row, so the timestamp must fit the database precision (microseconds); it is never truncated. */
    private static Instant instant(String s) {
        if (s == null || s.isBlank()) throw new IllegalArgumentException("submittedAt is required");
        Instant at;
        try {
            at = Instant.parse(s.trim());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid submittedAt");
        }
        if (at.getNano() % 1000 != 0) throw new IllegalArgumentException("invalid submittedAt");
        return at;
    }

    /** The read-back row carries the seal recomputed from its stored columns, so the checksum also proves the stored row still verifies. */
    private static Submission resealed(Submission b) {
        String seal = Forms.seal(b.formCode(), b.lockedVersion(), b.patientId(), b.submittedByActor(), b.submittedAt(), b.values());
        return new Submission(b.id(), b.facilityId(), b.formId(), b.formCode(), b.formTitle(), b.lockedVersion(), b.lockedVersionLabel(), b.patientId(), b.patientName(), b.submittedByActor(), b.submittedAt(), b.values(), seal);
    }

    static String line(Submission s) {
        return String.join("|", "FSUB", s.id(), s.facilityId(), s.formId(), s.formCode(), s.formTitle(), String.valueOf(s.lockedVersion()), s.lockedVersionLabel(), s.patientId(), s.patientName(),
                s.submittedByActor(), String.valueOf(s.submittedAt().toEpochMilli() * 1000 + s.submittedAt().getNano() / 1000 % 1000), s.verificationHash());
    }

    static String identity(String id, String hash) { return String.join("|", "FSUB-ID", id, String.valueOf(hash)); }
}
