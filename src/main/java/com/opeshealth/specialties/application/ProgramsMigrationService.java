package com.opeshealth.specialties.application;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.domain.Programs.Hiv;
import com.opeshealth.specialties.domain.Programs.HivStatus;
import com.opeshealth.specialties.domain.Programs.Pregnancy;
import com.opeshealth.specialties.domain.Programs.PregnancyStatus;
import com.opeshealth.specialties.domain.Programs.ProgramValidationException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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
 * Imports legacy antenatal and HIV/ART programme enrolments ({@code state.pregnancyRecords}, {@code state.hivRecords}; TypeScript PregnancyRecord /
 * HIVProgramRecord, types/index.ts:443-462) into the typed tables. Admin only; idempotent (existing ids skipped, never overwritten); validating; reconciled
 * through {@link Reconciliation}. Field-by-field port, no clinical rule added (D38): only the structural checks the typed tables already enforce.
 *
 * <p>HIV data: no HIV field value (regimen, viral load, CD4, dates, status) is ever logged, put in an exception message or in a rejection reason; reasons
 * name the field only. Unexpected failures on an HIV record are reported with a fixed generic reason. The completion event carries counts only.
 *
 * <p>The legacy records carry no enrolment timestamp or enrolling user: {@code enrolled_at} is the import run time and {@code enrolled_by_actor} is
 * {@code legacy-import}.
 */
public class ProgramsMigrationService {
    public static final String MODULE = "specialties";
    public static final String LEGACY_ACTOR = "legacy-import";
    private static final String HIV_GENERIC = "record could not be imported";

    public record LegacyPregnancy(String id, String patientId, String expectedDeliveryDate, Double gravidity, Double parity, String status, List<String> riskFactors) {}
    public record LegacyHiv(String id, String patientId, String enrollmentDate, String artStartDate, String regimen, Double latestViralLoad, Double latestCD4, String status) {}
    public record LegacyExport(List<LegacyPregnancy> pregnancyRecords, List<LegacyHiv> hivRecords) {}

    /** A rejection whose message is safe to report for an HIV record (built only from field names, never values). */
    private static final class SafeRejection extends RuntimeException {
        SafeRejection(String m) { super(m, null, false, false); }
    }

    private final TenantScopedTransactions tx;
    private final SpecialtiesRepository repo;
    private final PatientDirectory patients;
    private final SpecialtiesEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public ProgramsMigrationService(TenantScopedTransactions tx, SpecialtiesRepository repo, PatientDirectory patients, SpecialtiesEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new SpecialtiesException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new SpecialtiesException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new SpecialtiesException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyPregnancy> pregs = nz(export == null ? null : export.pregnancyRecords());
        List<LegacyHiv> hivs = nz(export == null ? null : export.hivRecords());
        try {
            Reconciliation.checkSizes(pregs, hivs);
        } catch (IllegalArgumentException e) {
            throw new SpecialtiesException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Map<String, PatientSummary> cache = new HashMap<>();

            EntityRun pe = new EntityRun("pregnancyRecords", pregs.size());
            Map<String, Pregnancy> seenP = new HashMap<>();
            for (LegacyPregnancy lp : pregs) {
                String id = lp == null ? null : lp.id();
                try {
                    Pregnancy p = toPregnancy(ctx, facilityId, lp, now, cache);
                    Optional<Pregnancy> existing = seenP.containsKey(p.id()) ? Optional.of(seenP.get(p.id())) : repo.findPregnancy(ctx.tenantId(), p.id());
                    if (existing.isPresent()) {
                        if (!existing.get().patientId().equals(p.patientId())) { pe.reject(id, "id already exists for another patient"); continue; }
                        seenP.putIfAbsent(p.id(), existing.get());
                        pe.skip(identity(p), identity(existing.get()));
                        continue;
                    }
                    seenP.put(p.id(), p);
                    if (dryRun) { pe.imported(line(p), line(p)); continue; }
                    repo.insertPregnancy(ctx.tenantId(), p);
                    pe.imported(line(p), line(repo.findPregnancy(ctx.tenantId(), p.id()).orElseThrow()));
                } catch (RuntimeException e) {
                    pe.reject(id, e.getMessage());
                }
            }

            EntityRun he = new EntityRun("hivRecords", hivs.size());
            Map<String, Hiv> seenH = new HashMap<>();
            for (LegacyHiv lh : hivs) {
                String id = lh == null ? null : lh.id();
                try {
                    Hiv h = toHiv(ctx, facilityId, lh, now, cache);
                    Optional<Hiv> existing = seenH.containsKey(h.id()) ? Optional.of(seenH.get(h.id())) : repo.findHiv(ctx.tenantId(), h.id());
                    if (existing.isPresent()) {
                        if (!existing.get().patientId().equals(h.patientId())) { he.reject(id, "id already exists for another patient"); continue; }
                        seenH.putIfAbsent(h.id(), existing.get());
                        he.skip(identity(h), identity(existing.get()));
                        continue;
                    }
                    seenH.put(h.id(), h);
                    if (dryRun) { he.imported(line(h), line(h)); continue; }
                    repo.insertHiv(ctx.tenantId(), h);
                    he.imported(line(h), line(repo.findHiv(ctx.tenantId(), h.id()).orElseThrow()));
                } catch (SafeRejection e) {
                    he.reject(id, e.getMessage());
                } catch (RuntimeException e) {
                    he.reject(id, HIV_GENERIC);   // never e.getMessage(): a lower layer could quote a value
                }
            }

            var all = List.of(pe.finish(), he.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "specialties.migration.completed",
                        "{\"runId\":\"" + runId + "\",\"pregnancyRecords\":" + all.get(0).imported() + ",\"hivRecords\":" + all.get(1).imported() + "}");
            }
            return report;
        });
    }

    private Pregnancy toPregnancy(TenantContext ctx, String facility, LegacyPregnancy lp, Instant now, Map<String, PatientSummary> cache) {
        if (lp == null) throw new IllegalArgumentException("empty record");
        validId(lp.id());
        PatientSummary pt = patient(ctx, facility, lp.patientId(), cache);
        LocalDate edd = date(lp.expectedDeliveryDate(), "expectedDeliveryDate", true);
        int g = count(lp.gravidity(), "gravidity"), p = count(lp.parity(), "parity");
        if (lp.status() == null || lp.status().isBlank()) throw new IllegalArgumentException("status is required");
        PregnancyStatus status;
        try { status = PregnancyStatus.fromDb(lp.status()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("invalid status '" + lp.status() + "'"); }
        try {
            return new Pregnancy(lp.id(), pt.facilityId(), pt.id(), edd, g, p, status, lp.riskFactors(), LEGACY_ACTOR, now, 1);
        } catch (ProgramValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    /** Every failure here is a {@link SafeRejection} naming a field, never quoting a value. */
    private Hiv toHiv(TenantContext ctx, String facility, LegacyHiv lh, Instant now, Map<String, PatientSummary> cache) {
        if (lh == null) throw new SafeRejection("empty record");
        try { validId(lh.id()); } catch (IllegalArgumentException e) { throw new SafeRejection("invalid id"); }
        PatientSummary pt;
        try { pt = patient(ctx, facility, lh.patientId(), cache); } catch (IllegalArgumentException e) { throw new SafeRejection(e.getMessage()); }
        LocalDate enrol = hivDate(lh.enrollmentDate(), "enrollmentDate", true);
        LocalDate art = hivDate(lh.artStartDate(), "artStartDate", false);
        if (lh.regimen() == null || lh.regimen().isBlank()) throw new SafeRejection("regimen is required");
        if (lh.regimen().length() > 200) throw new SafeRejection("regimen is longer than 200 characters");
        Long vl = hivAmount(lh.latestViralLoad(), "latestViralLoad"), cd4 = hivAmount(lh.latestCD4(), "latestCD4");
        if (lh.status() == null || lh.status().isBlank()) throw new SafeRejection("status is required");
        HivStatus status;
        try { status = HivStatus.fromDb(lh.status()); } catch (RuntimeException e) { throw new SafeRejection("invalid status"); }
        try {
            return new Hiv(lh.id(), pt.facilityId(), pt.id(), enrol, art, lh.regimen(), vl, cd4, status, LEGACY_ACTOR, now, 1);
        } catch (ProgramValidationException e) {
            throw new SafeRejection(e.getMessage());   // domain messages name fields only
        }
    }

    private PatientSummary patient(TenantContext ctx, String facility, String patientId, Map<String, PatientSummary> cache) {
        if (patientId == null || patientId.isBlank()) throw new IllegalArgumentException("patientId is required");
        PatientSummary s = cache.get(patientId);
        if (s == null) {
            s = patients.find(ctx, patientId).orElseThrow(() -> new IllegalArgumentException("unknown patient"));
            cache.put(patientId, s);
        }
        if (!facility.equals(s.facilityId())) throw new IllegalArgumentException("patient is registered in another facility");
        return s;
    }

    private static int count(Double d, String field) {
        if (d == null) throw new IllegalArgumentException(field + " is required");
        if (d.isNaN() || d.isInfinite() || d != Math.rint(d) || d < 0 || d > Integer.MAX_VALUE) throw new IllegalArgumentException(field + " must be a non-negative whole number");
        return d.intValue();
    }

    private static Long hivAmount(Double d, String field) {
        if (d == null) return null;
        if (d.isNaN() || d.isInfinite() || d != Math.rint(d) || d < 0 || d > 9.0e15) throw new SafeRejection(field + " must be a non-negative whole number");
        return d.longValue();
    }

    private static LocalDate hivDate(String s, String field, boolean required) {
        try { return date(s, field, required); } catch (IllegalArgumentException e) { throw new SafeRejection(required && blank(s) == null ? field + " is required" : "invalid " + field); }
    }

    /** ISO date, or the date part of an ISO timestamp (the legacy forms stored {@code YYYY-MM-DD}). */
    private static LocalDate date(String s, String field, boolean required) {
        if (blank(s) == null) {
            if (required) throw new IllegalArgumentException(field + " is required");
            return null;
        }
        try {
            if (s.length() == 10) return LocalDate.parse(s);
            Instant.parse(s);
            return LocalDate.parse(s.substring(0, 10));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    // ---- canonical lines ----------------------------------------------------------------------------------------------------
    static String line(Pregnancy p) {
        return String.join("|", "PREG", p.id(), n(p.facilityId()), p.patientId(), p.expectedDeliveryDate().toString(), String.valueOf(p.gravidity()), String.valueOf(p.parity()), p.status().db(),
                String.join("~", p.riskFactors()), p.enrolledByActor(), String.valueOf(p.enrolledAt().toEpochMilli()));
    }

    static String identity(Pregnancy p) { return String.join("|", "PREG-ID", p.id(), p.patientId()); }

    static String line(Hiv h) {
        return String.join("|", "HIV", h.id(), n(h.facilityId()), h.patientId(), h.enrollmentDate().toString(), n(h.artStartDate()), h.regimen(), n(h.latestViralLoad()), n(h.latestCd4()), h.status().db(),
                h.enrolledByActor(), String.valueOf(h.enrolledAt().toEpochMilli()));
    }

    static String identity(Hiv h) { return String.join("|", "HIV-ID", h.id(), h.patientId()); }
}
