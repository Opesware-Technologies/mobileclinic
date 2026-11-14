package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.domain.Encounter;
import com.opeshealth.outpatient_clinical.domain.Encounter.ClinicianRole;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.outpatient_clinical.domain.Preconsult;
import com.opeshealth.outpatient_clinical.domain.TriageScoring.Acuity;
import com.opeshealth.outpatient_clinical.domain.TriageVitals;
import com.opeshealth.outpatient_clinical.domain.VitalSigns;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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
 * Imports the legacy TypeScript offline state (preconsults, vitals, encounters with embedded prescriptions and lab tests, follow-ups) into the typed
 * outpatient tables. Admin only; one tenant-scoped transaction; idempotent (existing ids are skipped, never overwritten); validating (a bad record is
 * rejected with a reason, never silently dropped, and never aborts the run); reconciled through {@link Reconciliation}; dry run and real run produce
 * identical counts because both walk the same validation and existence checks (a dry run just writes nothing).
 *
 * <p>Patients are resolved ONLY through {@link PatientDirectory} (the patient_access public API). Records keep their legacy ids and timestamps. What
 * differs from a live recording is deliberate: no domain event is raised for imported encounters (the stock deduction already happened in the legacy
 * app), the clinician actor is the literal {@value #LEGACY_ACTOR} (the legacy state stores no token identity), triage acuity is the one STORED in the
 * legacy record (history is not re-scored), an encounter's creation time is its legacy date at 00:00 UTC (the legacy record has no timestamp), and imported
 * waiting visits stay waiting. Legacy encounters delete the waiting visit they close, so a legacy encounter's {@code preconsultId} usually points at a row
 * that no longer exists: the reference is kept (no foreign key), but vitals of a missing visit cannot be stored and are rejected with that reason.
 */
public class OutpatientMigrationService {
    public static final String MODULE = "outpatient_clinical";
    public static final String LEGACY_ACTOR = "legacy-import";

    // ---- legacy input (field names as in src/types/index.ts; numbers are Double so a fractional value is a per-record rejection, not a failed request) ----
    public record LegacyVitals(Double systolicBp, Double diastolicBp, Double heartRate, Double respiratoryRate, Double temperatureC, Double spO2Percent,
                               Double bloodGlucoseMgDl, Double weightKg) {}
    public record LegacyPreconsult(String id, String patientId, String patientName, String clinicNumber, String reasonForVisit, List<String> symptoms, String symptomNotes,
                                   Double durationValue, String durationUnit, Boolean tookPriorMedication, String priorMedicationDetails, Double painScore,
                                   String triageAcuity, String createdAt) {}
    public record LegacyVitalsRecord(String id, String patientId, String preconsultId, LegacyVitals vitals, String recordedBy, String recordedAt, String acuity) {}
    public record LegacyLabTest(String id, String testName, String result, String conductedAt, String notes) {}
    public record LegacyPrescription(String medicationId, String medicationName, String dosage, String frequency, Double durationDays, Double quantityDispensed, String instructions) {}
    public record LegacyEncounter(String id, String patientId, String patientName, String clinicNumber, String preconsultId, String clinicianName, String clinicianRole,
                                  String date, String chiefComplaint, String examinationNotes, String primaryDiagnosis, String secondaryDiagnosis, LegacyVitals vitals,
                                  List<LegacyLabTest> labTests, List<LegacyPrescription> prescriptions, Boolean followUpRequired, String followUpDate, String followUpReason,
                                  String encounterNotes) {}
    public record LegacyFollowUp(String id, String patientId, String patientName, String patientPhone, String encounterId, String dueDate, String reason, String assignedStaff,
                                 String status, List<String> contactNotes, String lastContactedAt) {}
    /** The parts of the legacy DatabaseState this importer reads; every other key of the exported JSON is ignored. */
    public record LegacyExport(List<LegacyPreconsult> preconsults, List<LegacyVitalsRecord> vitals, List<LegacyEncounter> encounters, List<LegacyFollowUp> followups) {}

    private static final String BULK_PREFIX = "enc-bulk-";   // the legacy bulk-campaign follow-up used a fake encounter id (offlineSqlEngine bulk action)

    private final TenantScopedTransactions tx;
    private final OutpatientRepository repo;
    private final PatientDirectory patients;
    private final OutpatientEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public OutpatientMigrationService(TenantScopedTransactions tx, OutpatientRepository repo, PatientDirectory patients, OutpatientEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new OutpatientException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyPreconsult> pre = nz(export == null ? null : export.preconsults());
        List<LegacyVitalsRecord> vit = nz(export == null ? null : export.vitals());
        List<LegacyEncounter> enc = nz(export == null ? null : export.encounters());
        List<LegacyFollowUp> fus = nz(export == null ? null : export.followups());
        try {
            Reconciliation.checkSizes(pre, vit, enc, fus);
        } catch (IllegalArgumentException e) {
            throw new OutpatientException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Run run = new Run(ctx, facilityId, dryRun);
            List<Reconciliation.EntityReport> all = List.of(preconsults(run, pre), vitals(run, vit), encounters(run, enc), followUps(run, fus));
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "outpatient_clinical.migration.completed",
                        "{\"runId\":\"" + runId + "\",\"preconsults\":" + all.get(0).imported() + ",\"vitals\":" + all.get(1).imported() + ",\"encounters\":" + all.get(2).imported()
                                + ",\"followUps\":" + all.get(3).imported() + "}");
            }
            return report;
        });
    }

    /** State of one run: what has been accepted so far (so later entity types and a dry run see the same world a real run would). */
    private final class Run {
        final TenantContext ctx;
        final String facility;
        final boolean dryRun;
        final Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        final Map<String, Optional<PatientSummary>> patientCache = new HashMap<>();
        final Map<String, String> acceptedPreconsults = new HashMap<>();   // id -> patientId
        final Set<String> acceptedVitals = new HashSet<>();
        final Map<String, String> acceptedEncounters = new HashMap<>();    // id -> patientId
        final Set<String> acceptedFollowUps = new HashSet<>();

        Run(TenantContext ctx, String facility, boolean dryRun) { this.ctx = ctx; this.facility = facility; this.dryRun = dryRun; }

        PatientSummary patient(String patientId) {
            if (patientId == null || patientId.isBlank()) throw new IllegalArgumentException("patientId is required");
            Optional<PatientSummary> p = patientCache.computeIfAbsent(patientId, id -> patients.find(ctx, id));
            PatientSummary s = p.orElseThrow(() -> new IllegalArgumentException("unknown patient " + patientId));
            if (!facility.equals(s.facilityId())) throw new IllegalArgumentException("patient " + patientId + " is registered in another facility");
            return s;
        }
    }

    // ---- preconsults ----------------------------------------------------------------------------------------------------
    private Reconciliation.EntityReport preconsults(Run r, List<LegacyPreconsult> src) {
        EntityRun er = new EntityRun("preconsults", src.size());
        for (LegacyPreconsult lp : src) {
            String id = lp == null ? null : lp.id();
            try {
                Preconsult p = toPreconsult(r, lp);
                Optional<Preconsult> existing = r.acceptedPreconsults.containsKey(p.id()) ? Optional.of(p) : repo.findPreconsult(r.ctx.tenantId(), p.id());
                if (existing.isPresent()) {
                    if (!existing.get().patientId().equals(p.patientId())) { er.reject(id, "id already exists for another patient"); continue; }
                    r.acceptedPreconsults.put(p.id(), p.patientId());
                    er.skip(line(p), line(existing.get()));
                    continue;
                }
                r.acceptedPreconsults.put(p.id(), p.patientId());
                if (r.dryRun) { er.imported(line(p), line(p)); continue; }
                repo.insertPreconsult(r.ctx.tenantId(), p);
                er.imported(line(p), line(repo.findPreconsult(r.ctx.tenantId(), p.id()).orElseThrow()));
            } catch (RuntimeException e) {
                er.reject(id, e.getMessage());
            }
        }
        return er.finish();
    }

    private Preconsult toPreconsult(Run r, LegacyPreconsult lp) {
        if (lp == null) throw new IllegalArgumentException("empty record");
        validId(lp.id());
        PatientSummary pt = r.patient(lp.patientId());
        required(lp.patientName(), "patientName"); required(lp.clinicNumber(), "clinicNumber"); required(lp.reasonForVisit(), "reasonForVisit");
        len(lp.patientName(), 200, "patientName"); len(lp.clinicNumber(), 40, "clinicNumber"); len(lp.reasonForVisit(), 500, "reasonForVisit");
        len(lp.symptomNotes(), 2000, "symptomNotes"); len(lp.priorMedicationDetails(), 1000, "priorMedicationDetails");
        nz(lp.symptoms()).forEach(s -> len(s, 200, "symptom"));
        if (lp.tookPriorMedication() == null) throw new IllegalArgumentException("tookPriorMedication is required");
        int duration = whole(lp.durationValue(), "durationValue");
        int pain = whole(lp.painScore(), "painScore");
        Preconsult.DurationUnit unit = lp.durationUnit() == null ? null : Preconsult.DurationUnit.fromDb(lp.durationUnit());
        Acuity acuity = acuity(lp.triageAcuity(), "triageAcuity");
        return new Preconsult(lp.id(), pt.facilityId(), pt.id(), lp.patientName(), lp.clinicNumber(), lp.reasonForVisit(), lp.symptoms(), blank(lp.symptomNotes()), duration, unit,
                lp.tookPriorMedication(), blank(lp.priorMedicationDetails()), pain, acuity, Preconsult.Status.WAITING, LEGACY_ACTOR, instant(lp.createdAt(), "createdAt", r.now, true), 1);
    }

    // ---- vitals -------------------------------------------------------------------------------------------------------------
    private Reconciliation.EntityReport vitals(Run r, List<LegacyVitalsRecord> src) {
        EntityRun er = new EntityRun("vitals", src.size());
        for (LegacyVitalsRecord lv : src) {
            String id = lv == null ? null : lv.id();
            try {
                if (lv == null) throw new IllegalArgumentException("empty record");
                validId(lv.id());
                PatientSummary pt = r.patient(lv.patientId());
                required(lv.preconsultId(), "preconsultId");
                String owner = r.acceptedPreconsults.get(lv.preconsultId());
                if (owner == null) owner = repo.findPreconsult(r.ctx.tenantId(), lv.preconsultId()).map(Preconsult::patientId).orElse(null);
                if (owner == null) throw new IllegalArgumentException("unknown preconsult " + lv.preconsultId() + " (the legacy app deletes the waiting visit when its encounter is recorded)");
                if (!owner.equals(pt.id())) throw new IllegalArgumentException("the visit belongs to another patient");
                required(lv.recordedBy(), "recordedBy"); len(lv.recordedBy(), 120, "recordedBy");
                TriageVitals v = new TriageVitals(lv.id(), lv.preconsultId(), pt.id(), vitalSigns(lv.vitals(), true), acuity(lv.acuity(), "acuity"), lv.recordedBy(), instant(lv.recordedAt(), "recordedAt", r.now, true));
                Optional<TriageVitals> existing = r.acceptedVitals.contains(v.id()) ? Optional.of(v) : repo.findVitals(r.ctx.tenantId(), v.id());
                if (existing.isPresent()) {
                    r.acceptedVitals.add(v.id());
                    er.skip(line(v), line(existing.get()));
                    continue;
                }
                r.acceptedVitals.add(v.id());
                if (r.dryRun) { er.imported(line(v), line(v)); continue; }
                repo.insertVitals(r.ctx.tenantId(), pt.facilityId(), v);
                er.imported(line(v), line(repo.findVitals(r.ctx.tenantId(), v.id()).orElseThrow()));
            } catch (RuntimeException e) {
                er.reject(id, e.getMessage());
            }
        }
        return er.finish();
    }

    // ---- encounters ---------------------------------------------------------------------------------------------------------
    private Reconciliation.EntityReport encounters(Run r, List<LegacyEncounter> src) {
        EntityRun er = new EntityRun("encounters", src.size());
        for (LegacyEncounter le : src) {
            String id = le == null ? null : le.id();
            try {
                Encounter e = toEncounter(r, le);
                Optional<Encounter> existing = r.acceptedEncounters.containsKey(e.id()) ? Optional.of(e) : repo.findEncounter(r.ctx.tenantId(), e.id());
                if (existing.isPresent()) {
                    if (!existing.get().patientId().equals(e.patientId())) { er.reject(id, "id already exists for another patient"); continue; }
                    r.acceptedEncounters.put(e.id(), e.patientId());
                    er.skip(line(e), line(existing.get()));
                    continue;
                }
                r.acceptedEncounters.put(e.id(), e.patientId());
                if (r.dryRun) { er.imported(line(e), line(e)); continue; }
                repo.insertEncounter(r.ctx.tenantId(), e);
                er.imported(line(e), line(repo.findEncounter(r.ctx.tenantId(), e.id()).orElseThrow()));
            } catch (RuntimeException ex) {
                er.reject(id, ex.getMessage());
            }
        }
        return er.finish();
    }

    private Encounter toEncounter(Run r, LegacyEncounter le) {
        if (le == null) throw new IllegalArgumentException("empty record");
        validId(le.id());
        PatientSummary pt = r.patient(le.patientId());
        required(le.patientName(), "patientName"); required(le.clinicNumber(), "clinicNumber"); required(le.clinicianName(), "clinicianName");
        len(le.patientName(), 200, "patientName"); len(le.clinicNumber(), 40, "clinicNumber"); len(le.clinicianName(), 200, "clinicianName");
        len(le.chiefComplaint(), 1000, "chiefComplaint"); len(le.primaryDiagnosis(), 500, "primaryDiagnosis"); len(le.secondaryDiagnosis(), 500, "secondaryDiagnosis");
        len(le.followUpReason(), 500, "followUpReason");
        if (le.preconsultId() != null) len(le.preconsultId(), 120, "preconsultId");
        if (le.clinicianRole() == null) throw new IllegalArgumentException("clinicianRole is required");
        ClinicianRole role = ClinicianRole.fromDb(le.clinicianRole());
        if (le.followUpRequired() == null) throw new IllegalArgumentException("followUpRequired is required");
        LocalDate date = date(le.date(), "date");
        LocalDate fuDate = le.followUpDate() == null || le.followUpDate().isBlank() ? null : date(le.followUpDate(), "followUpDate");
        List<Encounter.LabTest> labs = new ArrayList<>();
        for (LegacyLabTest l : nz(le.labTests())) {
            if (l == null) throw new IllegalArgumentException("empty lab test");
            len(l.testName(), 200, "lab test name"); len(l.result(), 200, "lab test result"); len(l.notes(), 1000, "lab test notes");
            labs.add(new Encounter.LabTest(l.testName(), l.result(), instant(l.conductedAt(), "lab test conductedAt", r.now, false), blank(l.notes())));
        }
        List<Encounter.PrescribedItem> rx = new ArrayList<>();
        for (LegacyPrescription p : nz(le.prescriptions())) {
            if (p == null) throw new IllegalArgumentException("empty prescription");
            len(p.medicationName(), 200, "medicationName"); len(p.dosage(), 200, "dosage"); len(p.frequency(), 200, "frequency"); len(p.instructions(), 1000, "instructions");
            rx.add(new Encounter.PrescribedItem(p.medicationId(), p.medicationName(), p.dosage(), p.frequency(), whole(p.durationDays(), "durationDays"), whole(p.quantityDispensed(), "quantityDispensed"), p.instructions()));
        }
        return new Encounter(le.id(), pt.facilityId(), pt.id(), le.patientName(), le.clinicNumber(), blank(le.preconsultId()), LEGACY_ACTOR, le.clinicianName(), role, date,
                le.chiefComplaint(), le.examinationNotes(), le.primaryDiagnosis(), blank(le.secondaryDiagnosis()), vitalSigns(le.vitals(), false), labs, rx, le.followUpRequired(), fuDate,
                blank(le.followUpReason()), blank(le.encounterNotes()), date.atStartOfDay().toInstant(ZoneOffset.UTC));
    }

    // ---- follow-ups ---------------------------------------------------------------------------------------------------------
    private Reconciliation.EntityReport followUps(Run r, List<LegacyFollowUp> src) {
        EntityRun er = new EntityRun("followups", src.size());
        for (LegacyFollowUp lf : src) {
            String id = lf == null ? null : lf.id();
            try {
                FollowUp f = toFollowUp(r, lf);
                Optional<FollowUp> existing = r.acceptedFollowUps.contains(f.id()) ? Optional.of(f) : repo.findFollowUp(r.ctx.tenantId(), f.id());
                if (existing.isPresent()) {
                    if (!existing.get().patientId().equals(f.patientId())) { er.reject(id, "id already exists for another patient"); continue; }
                    r.acceptedFollowUps.add(f.id());
                    er.skip(identity(f), identity(existing.get()));
                    continue;
                }
                r.acceptedFollowUps.add(f.id());
                if (r.dryRun) { er.imported(line(f), line(f)); continue; }
                repo.insertFollowUp(r.ctx.tenantId(), f, LEGACY_ACTOR);
                er.imported(line(f), line(repo.findFollowUp(r.ctx.tenantId(), f.id()).orElseThrow()));
            } catch (RuntimeException e) {
                er.reject(id, e.getMessage());
            }
        }
        return er.finish();
    }

    private FollowUp toFollowUp(Run r, LegacyFollowUp lf) {
        if (lf == null) throw new IllegalArgumentException("empty record");
        validId(lf.id());
        PatientSummary pt = r.patient(lf.patientId());
        required(lf.patientName(), "patientName"); required(lf.assignedStaff(), "assignedStaff"); required(lf.reason(), "reason"); required(lf.status(), "status");
        len(lf.patientName(), 200, "patientName"); len(lf.assignedStaff(), 200, "assignedStaff"); len(lf.reason(), 600, "reason");
        String phone = lf.patientPhone() == null ? pt.phone() : lf.patientPhone();
        len(phone, 40, "patientPhone");
        if (phone == null) throw new IllegalArgumentException("patientPhone is required");
        FollowUp.Origin origin;
        String encounterId;
        if (lf.encounterId() == null || lf.encounterId().isBlank()) throw new IllegalArgumentException("encounterId is required");
        if (lf.encounterId().startsWith(BULK_PREFIX)) {
            origin = FollowUp.Origin.BULK;
            encounterId = null;
        } else {
            origin = FollowUp.Origin.ENCOUNTER;
            encounterId = lf.encounterId();
            String owner = r.acceptedEncounters.get(encounterId);
            if (owner == null) owner = repo.findEncounter(r.ctx.tenantId(), encounterId).map(Encounter::patientId).orElse(null);
            if (owner == null) throw new IllegalArgumentException("unknown encounter " + encounterId);
            if (!owner.equals(pt.id())) throw new IllegalArgumentException("the encounter belongs to another patient");
        }
        Instant contacted = lf.lastContactedAt() == null || lf.lastContactedAt().isBlank() ? null : instant(lf.lastContactedAt(), "lastContactedAt", r.now, false);
        List<FollowUp.Note> notes = new ArrayList<>();
        for (String t : nz(lf.contactNotes())) {
            if (t == null || t.isBlank()) throw new IllegalArgumentException("blank contact note");
            len(t, 1000, "contact note");
            notes.add(new FollowUp.Note(t.trim(), LEGACY_ACTOR, contacted == null ? r.now : contacted));
        }
        return new FollowUp(lf.id(), pt.facilityId(), pt.id(), lf.patientName(), phone, encounterId, origin, date(lf.dueDate(), "dueDate"), lf.reason(), lf.assignedStaff(),
                FollowUp.Status.fromDb(lf.status()), contacted, notes, 1);
    }

    // ---- parsing helpers ----------------------------------------------------------------------------------------------------
    private static int whole(Double d, String field) {
        if (d == null) throw new IllegalArgumentException(field + " is required");
        if (d.isNaN() || d.isInfinite() || d != Math.rint(d) || Math.abs(d) > Integer.MAX_VALUE) throw new IllegalArgumentException(field + " must be a whole number");
        return d.intValue();
    }

    private static Acuity acuity(String s, String field) {
        if (s == null) throw new IllegalArgumentException(field + " is required");
        return Acuity.valueOf(s.toUpperCase());
    }

    private static Instant instant(String s, String field, Instant whenMissing, boolean allowMissing) {
        if (s == null || s.isBlank()) {
            if (allowMissing) return whenMissing;
            throw new IllegalArgumentException(field + " is required");
        }
        try {
            return Instant.parse(s).truncatedTo(ChronoUnit.MICROS);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    private static LocalDate date(String s, String field) {
        if (s == null || s.length() < 10) throw new IllegalArgumentException(field + " is required (YYYY-MM-DD)");
        try {
            return LocalDate.parse(s.substring(0, 10));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    /** Stored columns are numeric(p,s): refuse a value the column would round or overflow (silent rounding would change a clinical measurement). */
    private static Double stored(Double v, int precision, int scale, String name) {
        if (v == null) return null;
        if (v < 0 || v.isNaN() || v.isInfinite()) throw new IllegalArgumentException(name + " must be a non-negative number");
        double scaled = v * Math.pow(10, scale);
        if (Math.abs(scaled - Math.rint(scaled)) > 1e-6) throw new IllegalArgumentException(name + " has more than " + scale + " decimal place(s)");
        if (v >= Math.pow(10, precision - scale)) throw new IllegalArgumentException(name + " is out of range");
        return v;
    }

    private static VitalSigns vitalSigns(LegacyVitals v, boolean triage) {
        if (v == null) return VitalSigns.none();
        return new VitalSigns(stored(v.systolicBp(), 6, 1, "systolicBp"), stored(v.diastolicBp(), 6, 1, "diastolicBp"), stored(v.heartRate(), 6, 1, "heartRate"),
                stored(v.respiratoryRate(), 6, 1, "respiratoryRate"), stored(v.temperatureC(), 5, 2, "temperatureC"), stored(v.spO2Percent(), 5, 1, "spO2Percent"),
                stored(v.bloodGlucoseMgDl(), 7, 1, "bloodGlucoseMgDl"), stored(v.weightKg(), 6, 2, "weightKg"));
    }

    // ---- canonical lines (identical on the source side and when read back) -----------------------------------------------------------
    private static String vs(VitalSigns v) {
        return String.join(",", n(v.systolicBp()), n(v.diastolicBp()), n(v.heartRate()), n(v.respiratoryRate()), n(v.temperatureC()), n(v.spO2Percent()), n(v.bloodGlucoseMgDl()), n(v.weightKg()));
    }

    static String line(Preconsult p) {
        return String.join("|", "PC", p.id(), p.patientId(), p.patientName(), p.clinicNumber(), p.reasonForVisit(), String.join(";", p.symptoms()), n(p.symptomNotes()),
                String.valueOf(p.durationValue()), p.durationUnit().db(), String.valueOf(p.tookPriorMedication()), n(p.priorMedicationDetails()), String.valueOf(p.painScore()),
                p.acuity().db(), String.valueOf(p.createdAt().toEpochMilli()));
    }

    static String line(TriageVitals v) {
        return String.join("|", "TV", v.id(), v.preconsultId(), v.patientId(), vs(v.vitals()), v.acuity().db(), v.recordedBy(), String.valueOf(v.recordedAt().toEpochMilli()));
    }

    static String line(Encounter e) {
        StringBuilder labs = new StringBuilder(), rx = new StringBuilder();
        e.labTests().forEach(l -> labs.append(l.testName()).append('~').append(l.result()).append('~').append(l.conductedAt().toEpochMilli()).append('~').append(n(l.notes())).append(';'));
        e.prescriptions().forEach(p -> rx.append(p.medicationId()).append('~').append(p.medicationName()).append('~').append(p.dosage()).append('~').append(p.frequency()).append('~')
                .append(p.durationDays()).append('~').append(p.quantityDispensed()).append('~').append(p.instructions()).append(';'));
        return String.join("|", "EN", e.id(), e.patientId(), e.patientName(), e.clinicNumber(), n(e.preconsultId()), e.clinicianName(), e.clinicianRole().db(), e.date().toString(),
                e.chiefComplaint(), e.examinationNotes(), e.primaryDiagnosis(), n(e.secondaryDiagnosis()), vs(e.vitals()), labs.toString(), rx.toString(),
                String.valueOf(e.followUpRequired()), n(e.followUpDate()), n(e.followUpReason()), n(e.encounterNotes()));
    }

    /** Skipped follow-ups compare identity only: status, contact time and notes legitimately move after the import. */
    static String identity(FollowUp f) {
        return String.join("|", "FU-ID", f.id(), f.patientId(), n(f.encounterId()), f.origin().db(), f.dueDate().toString(), f.reason());
    }

    static String line(FollowUp f) {
        return String.join("|", "FU", f.id(), f.patientId(), f.patientName(), f.patientPhone(), n(f.encounterId()), f.origin().db(), f.dueDate().toString(), f.reason(), f.assignedStaff(),
                f.status().db(), f.lastContactedAt() == null ? "" : String.valueOf(f.lastContactedAt().toEpochMilli()),
                String.join(";", f.notes().stream().map(FollowUp.Note::text).toList()));
    }
}
