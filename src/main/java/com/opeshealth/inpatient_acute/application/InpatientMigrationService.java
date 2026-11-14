package com.opeshealth.inpatient_acute.application;

import com.opeshealth.inpatient_acute.application.InpatientException.Kind;
import com.opeshealth.inpatient_acute.domain.Inpatient.*;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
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
 * Imports the legacy inpatient state ({@code wards}, {@code beds}, {@code admissions}, {@code nursingNotes}). Admin only; one tenant-scoped transaction;
 * idempotent (existing ids are skipped, never overwritten); validating (a bad record is rejected with a reason, never silently dropped, and never aborts the
 * run); reconciled through {@link Reconciliation}; dry run and real run walk the same checks and so report identical counts.
 *
 * <p>Patients resolve ONLY through {@link PatientDirectory} (patient_access public API) and must belong to the run's facility. Legacy ids, status and timestamps
 * are kept. Occupancy is validated across records, because TypeScript never checked it: a bed is OCCUPIED if and only if {@code currentAdmissionId} is set; that
 * admission must exist (in the file or the database), be {@code admitted}, name this bed and this bed's ward, and pass its own validation, otherwise the BED is
 * rejected (inconsistent occupancy); an {@code admitted} admission is imported only if its bed is imported/existing, occupied and pointing back at it, so a
 * second active admission for one bed is rejected with that reason and the first (the one the bed points at) wins. Discharged admissions need {@code
 * dischargeDate}; admitted/transferred ones must not have it. The legacy state stores no token identity, so the admitting, discharging and recording actors
 * are the literal {@value #LEGACY_ACTOR} (names stay in their own columns). Vital signs of a nursing note are stored as given (no range checks are invented).
 * Beds and wards have no facility except the ward's optional {@code facilityId}, which must equal the run's facility when present.
 */
public class InpatientMigrationService {
    public static final String MODULE = "inpatient_acute";
    public static final String LEGACY_ACTOR = "legacy-import";

    public record LegacyWard(String id, String name, String category, Double capacity, String facilityId) {}
    public record LegacyBed(String id, String wardId, String label, String status, String currentAdmissionId) {}
    public record LegacyAdmission(String id, String patientId, String patientName, String wardId, String bedId, String admittedAt, String admittedBy, String provisionalDiagnosis,
                                  String status, String dischargeDate, String summary) {}
    public record LegacyVitals(Double systolicBp, Double diastolicBp, Double heartRate, Double respiratoryRate, Double temperatureC, Double spO2Percent, Double bloodGlucoseMgDl, Double weightKg) {}
    public record LegacyNote(String id, String admissionId, String timestamp, String nurseName, LegacyVitals vitals, String observation, String interventions) {}
    /** The part of the legacy DatabaseState this importer reads; every other key is ignored. */
    public record LegacyExport(List<LegacyWard> wards, List<LegacyBed> beds, List<LegacyAdmission> admissions, List<LegacyNote> nursingNotes) {}

    private final TenantScopedTransactions tx;
    private final InpatientRepository repo;
    private final PatientDirectory patients;
    private final InpatientEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public InpatientMigrationService(TenantScopedTransactions tx, InpatientRepository repo, PatientDirectory patients, InpatientEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new InpatientException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new InpatientException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new InpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyWard> wards = nz(export == null ? null : export.wards());
        List<LegacyBed> beds = nz(export == null ? null : export.beds());
        List<LegacyAdmission> adms = nz(export == null ? null : export.admissions());
        List<LegacyNote> notes = nz(export == null ? null : export.nursingNotes());
        try {
            Reconciliation.checkSizes(wards, beds, adms, notes);
        } catch (IllegalArgumentException e) {
            throw new InpatientException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Run r = new Run(ctx, facilityId, dryRun);
            r.preValidateAdmissions(adms);
            List<Reconciliation.EntityReport> all = List.of(wards(r, wards), beds(r, beds), admissions(r, adms), notes(r, notes));
            r.checkOrphans();
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all), r.warnings);
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "inpatient_acute.migration.completed",
                        "{\"runId\":\"" + runId + "\",\"wards\":" + all.get(0).imported() + ",\"beds\":" + all.get(1).imported() + ",\"admissions\":" + all.get(2).imported() + ",\"nursingNotes\":" + all.get(3).imported() + "}");
            }
            return report;
        });
    }

    /** What has been accepted so far, so later entities and a dry run see the same world a real run would. */
    private final class Run {
        final TenantContext ctx;
        final String facility;
        final boolean dryRun;
        final Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        final Map<String, Optional<PatientSummary>> patientCache = new HashMap<>();
        final Map<String, Ward> wards = new HashMap<>();                 // accepted in this run
        final Map<String, Bed> beds = new HashMap<>();
        final Map<String, Admission> viableAdmissions = new HashMap<>(); // passed their own validation (patient, fields); bed link not yet checked
        final Map<String, Admission> admissions = new HashMap<>();       // accepted or existing
        final Set<String> bedKeys = new HashSet<>();
        final List<String> warnings = new ArrayList<>();

        Run(TenantContext ctx, String facility, boolean dryRun) { this.ctx = ctx; this.facility = facility; this.dryRun = dryRun; }

        PatientSummary patient(String patientId) {
            if (patientId == null || patientId.isBlank()) throw new IllegalArgumentException("patientId is required");
            PatientSummary s = patientCache.computeIfAbsent(patientId, id -> patients.find(ctx, id)).orElseThrow(() -> new IllegalArgumentException("unknown patient " + patientId));
            if (!facility.equals(s.facilityId())) throw new IllegalArgumentException("patient " + patientId + " is registered in another facility");
            return s;
        }

        Optional<Ward> ward(String id) {
            Ward w = wards.get(id);
            if (w != null) return Optional.of(w);
            return repo.findWard(ctx.tenantId(), id).filter(x -> facility.equals(x.facilityId()));
        }

        Optional<Bed> bed(String id) {
            Bed b = beds.get(id);
            if (b != null) return Optional.of(b);
            return repo.findBed(ctx.tenantId(), id, false).filter(x -> facility.equals(x.facilityId()));
        }

        /** First occurrence of each id that passes its own checks (patient, required fields, status/discharge consistency). The bed link is checked later. */
        void preValidateAdmissions(List<LegacyAdmission> src) {
            for (LegacyAdmission la : src) {
                try {
                    Admission a = toAdmission(this, la);
                    viableAdmissions.putIfAbsent(a.id(), a);
                } catch (RuntimeException ignored) {
                    // reported (with its reason) when the admissions entity is walked
                }
            }
        }

        void checkOrphans() {
            for (Bed b : beds.values()) {
                if (b.currentAdmissionId() != null && !admissions.containsKey(b.currentAdmissionId())) {
                    warnings.add("bed " + b.id() + " is occupied by admission " + b.currentAdmissionId() + " which was not imported");
                }
            }
        }
    }

    private static Instant instant(String s, String field) {
        if (s == null || s.isBlank()) throw new IllegalArgumentException(field + " is required");
        try {
            return Instant.parse(s.trim()).truncatedTo(ChronoUnit.MICROS);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    private static <E> E enumOf(String v, java.util.function.Function<String, E> f, String field) {
        if (v == null || v.isBlank()) throw new IllegalArgumentException(field + " is required");
        try { return f.apply(v.trim()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("invalid " + field + " '" + v + "'"); }
    }

    // ---- wards ----------------------------------------------------------------------------------------------------------
    private Reconciliation.EntityReport wards(Run r, List<LegacyWard> src) {
        EntityRun er = new EntityRun("wards", src.size());
        Set<String> seen = new HashSet<>();
        for (LegacyWard lw : src) {
            String id = lw == null ? null : lw.id();
            try {
                if (lw == null) throw new IllegalArgumentException("empty record");
                validId(lw.id());
                required(lw.name(), "name"); len(lw.name(), 200, "name");
                if (blank(lw.facilityId()) != null && !r.facility.equals(lw.facilityId())) throw new IllegalArgumentException("ward belongs to facility " + lw.facilityId() + ", not the run's facility");
                Ward w = new Ward(lw.id(), r.facility, lw.name(), enumOf(lw.category(), WardCategory::fromDb, "category"), whole(lw.capacity(), "capacity"), 1);
                if (seen.contains(w.id())) { er.skip(wardIdentity(w), wardIdentity(w)); continue; }
                Optional<Ward> existing = repo.findWard(r.ctx.tenantId(), w.id());
                if (existing.isPresent()) {
                    if (!r.facility.equals(existing.get().facilityId())) throw new IllegalArgumentException("id already used by a ward of another facility");
                    seen.add(w.id());
                    r.wards.put(w.id(), existing.get());
                    er.skip(wardIdentity(w), wardIdentity(existing.get()));
                    continue;
                }
                seen.add(w.id());
                r.wards.put(w.id(), w);
                if (r.dryRun) { er.imported(wardLine(w), wardLine(w)); continue; }
                repo.insertWard(r.ctx.tenantId(), w);
                er.imported(wardLine(w), wardLine(repo.findWard(r.ctx.tenantId(), w.id()).orElseThrow()));
            } catch (RuntimeException e) {
                er.reject(id, e.getMessage());
            }
        }
        return er.finish();
    }

    private static int whole(Double d, String field) {
        if (d == null) throw new IllegalArgumentException(field + " is required");
        if (d.isNaN() || d.isInfinite() || d != Math.rint(d) || d < 0 || d > Integer.MAX_VALUE) throw new IllegalArgumentException(field + " must be a non-negative whole number");
        return d.intValue();
    }

    // ---- beds -----------------------------------------------------------------------------------------------------------
    private Reconciliation.EntityReport beds(Run r, List<LegacyBed> src) {
        EntityRun er = new EntityRun("beds", src.size());
        Set<String> seen = new HashSet<>();
        for (LegacyBed lb : src) {
            String id = lb == null ? null : lb.id();
            try {
                if (lb == null) throw new IllegalArgumentException("empty record");
                validId(lb.id());
                required(lb.wardId(), "wardId"); required(lb.label(), "label"); len(lb.label(), 60, "label");
                BedStatus st = enumOf(lb.status(), BedStatus::fromDb, "status");
                String adm = blank(lb.currentAdmissionId());
                if ((st == BedStatus.OCCUPIED) != (adm != null)) throw new IllegalArgumentException("inconsistent occupancy: status " + st.db() + (adm == null ? " has no currentAdmissionId" : " has currentAdmissionId " + adm));
                if (r.ward(lb.wardId()).isEmpty()) throw new IllegalArgumentException("unknown ward " + lb.wardId());
                if (adm != null) checkOccupant(r, lb.id(), lb.wardId(), adm);
                Bed b = new Bed(lb.id(), r.facility, lb.wardId(), lb.label(), st, adm, 1);
                if (seen.contains(b.id())) { er.skip(bedIdentity(b), bedIdentity(b)); continue; }
                Optional<Bed> existing = repo.findBed(r.ctx.tenantId(), b.id(), false);
                if (existing.isPresent()) {
                    if (!r.facility.equals(existing.get().facilityId())) throw new IllegalArgumentException("id already used by a bed of another facility");
                    seen.add(b.id());
                    r.beds.put(b.id(), existing.get());
                    er.skip(bedIdentity(b), bedIdentity(existing.get()));
                    continue;
                }
                String key = b.wardId() + "|" + b.label();
                if (r.bedKeys.contains(key) || repo.bedLabelExists(r.ctx.tenantId(), b.wardId(), b.label())) throw new IllegalArgumentException("a bed labelled " + b.label() + " already exists in ward " + b.wardId());
                seen.add(b.id());
                r.bedKeys.add(key);
                r.beds.put(b.id(), b);
                if (r.dryRun) { er.imported(bedLine(b), bedLine(b)); continue; }
                repo.insertBed(r.ctx.tenantId(), b);
                er.imported(bedLine(b), bedLine(repo.findBed(r.ctx.tenantId(), b.id(), false).orElseThrow()));
            } catch (RuntimeException e) {
                er.reject(id, e.getMessage());
            }
        }
        return er.finish();
    }

    /** The occupant of an occupied bed must be a viable (or existing) admitted admission naming this bed and ward. */
    private void checkOccupant(Run r, String bedId, String wardId, String admissionId) {
        Admission a = r.viableAdmissions.get(admissionId);
        if (a == null) a = repo.findAdmission(r.ctx.tenantId(), admissionId, false).filter(x -> r.facility.equals(x.facilityId())).orElse(null);
        if (a == null) throw new IllegalArgumentException("inconsistent occupancy: admission " + admissionId + " is not in the export (or was rejected) and does not exist");
        if (a.status() != AdmissionStatus.ADMITTED) throw new IllegalArgumentException("inconsistent occupancy: admission " + admissionId + " is " + a.status().db() + ", not admitted");
        if (!bedId.equals(a.bedId())) throw new IllegalArgumentException("inconsistent occupancy: admission " + admissionId + " names bed " + a.bedId());
        if (!wardId.equals(a.wardId())) throw new IllegalArgumentException("inconsistent occupancy: admission " + admissionId + " names ward " + a.wardId());
    }

    // ---- admissions -----------------------------------------------------------------------------------------------------
    private Admission toAdmission(Run r, LegacyAdmission la) {
        if (la == null) throw new IllegalArgumentException("empty record");
        validId(la.id());
        required(la.wardId(), "wardId"); required(la.bedId(), "bedId");
        required(la.patientName(), "patientName"); len(la.patientName(), 200, "patientName");
        required(la.admittedBy(), "admittedBy"); len(la.admittedBy(), 200, "admittedBy");
        required(la.provisionalDiagnosis(), "provisionalDiagnosis");
        PatientSummary p = r.patient(la.patientId());
        AdmissionStatus st = enumOf(la.status(), AdmissionStatus::fromDb, "status");
        Instant admitted = instant(la.admittedAt(), "admittedAt");
        Instant discharged = blank(la.dischargeDate()) == null ? null : instant(la.dischargeDate(), "dischargeDate");
        if (st == AdmissionStatus.DISCHARGED && discharged == null) throw new IllegalArgumentException("a discharged admission needs dischargeDate");
        if (st != AdmissionStatus.DISCHARGED && discharged != null) throw new IllegalArgumentException("dischargeDate is set but the admission is " + st.db());
        if (discharged != null && discharged.isBefore(admitted)) throw new IllegalArgumentException("dischargeDate is before admittedAt");
        return new Admission(la.id(), r.facility, p.id(), la.patientName(), la.wardId(), la.bedId(), admitted, la.admittedBy(), LEGACY_ACTOR, la.provisionalDiagnosis(), st, discharged,
                discharged == null ? null : LEGACY_ACTOR, blank(la.summary()), 1);
    }

    private Reconciliation.EntityReport admissions(Run r, List<LegacyAdmission> src) {
        EntityRun er = new EntityRun("admissions", src.size());
        Set<String> seen = new HashSet<>();
        for (LegacyAdmission la : src) {
            String id = la == null ? null : la.id();
            try {
                Admission a = toAdmission(r, la);
                if (seen.contains(a.id())) { er.skip(admIdentity(a), admIdentity(a)); continue; }
                Optional<Admission> existing = repo.findAdmission(r.ctx.tenantId(), a.id(), false);
                if (existing.isPresent()) {
                    if (!r.facility.equals(existing.get().facilityId())) throw new IllegalArgumentException("id already used by an admission of another facility");
                    seen.add(a.id());
                    r.admissions.put(a.id(), existing.get());
                    er.skip(admIdentity(a), admIdentity(existing.get()));
                    continue;
                }
                Bed bed = r.bed(a.bedId()).orElseThrow(() -> new IllegalArgumentException("unknown bed " + a.bedId()));
                if (!bed.wardId().equals(a.wardId())) throw new IllegalArgumentException("bed " + bed.id() + " belongs to ward " + bed.wardId() + ", not " + a.wardId());
                if (a.status() == AdmissionStatus.ADMITTED) {
                    if (bed.status() != BedStatus.OCCUPIED) throw new IllegalArgumentException("inconsistent occupancy: bed " + bed.id() + " is " + bed.status().db() + " but the admission is admitted");
                    if (!a.id().equals(bed.currentAdmissionId())) throw new IllegalArgumentException("bed " + bed.id() + " already has an active admission (" + bed.currentAdmissionId() + "); a second one is not imported");
                }
                seen.add(a.id());
                r.admissions.put(a.id(), a);
                if (r.dryRun) { er.imported(admLine(a), admLine(a)); continue; }
                repo.importAdmission(r.ctx.tenantId(), a);
                er.imported(admLine(a), admLine(repo.findAdmission(r.ctx.tenantId(), a.id(), false).orElseThrow()));
            } catch (RuntimeException e) {
                er.reject(id, e.getMessage());
            }
        }
        return er.finish();
    }

    // ---- nursing notes --------------------------------------------------------------------------------------------------
    private Reconciliation.EntityReport notes(Run r, List<LegacyNote> src) {
        EntityRun er = new EntityRun("nursingNotes", src.size());
        Set<String> seen = new HashSet<>();
        for (LegacyNote ln : src) {
            String id = ln == null ? null : ln.id();
            try {
                if (ln == null) throw new IllegalArgumentException("empty record");
                validId(ln.id());
                required(ln.admissionId(), "admissionId"); required(ln.nurseName(), "nurseName"); len(ln.nurseName(), 200, "nurseName"); required(ln.observation(), "observation");
                Instant at = instant(ln.timestamp(), "timestamp");
                if (!r.admissions.containsKey(ln.admissionId())) throw new IllegalArgumentException("unknown admission " + ln.admissionId());
                NursingNote note = new NursingNote(ln.id(), r.facility, ln.admissionId(), ln.nurseName(), LEGACY_ACTOR, vitalsJson(ln.vitals()), ln.observation(), ln.interventions(), at);
                if (seen.contains(note.id())) { er.skip(noteIdentity(note), noteIdentity(note)); continue; }
                Optional<NursingNote> existing = repo.findNote(r.ctx.tenantId(), note.id());
                if (existing.isPresent()) {
                    seen.add(note.id());
                    er.skip(noteIdentity(note), noteIdentity(existing.get()));
                    continue;
                }
                seen.add(note.id());
                if (r.dryRun) { er.imported(noteLine(note), noteLine(note)); continue; }
                repo.insertNote(r.ctx.tenantId(), note);
                er.imported(noteLine(note), noteLine(repo.findNote(r.ctx.tenantId(), note.id()).orElseThrow()));
            } catch (RuntimeException e) {
                er.reject(id, e.getMessage());
            }
        }
        return er.finish();
    }

    /** Fixed field order, only the values present; a non-finite number is rejected. */
    static String vitalsJson(LegacyVitals v) {
        if (v == null) return null;
        String[] names = {"systolicBp", "diastolicBp", "heartRate", "respiratoryRate", "temperatureC", "spO2Percent", "bloodGlucoseMgDl", "weightKg"};
        Double[] vals = {v.systolicBp(), v.diastolicBp(), v.heartRate(), v.respiratoryRate(), v.temperatureC(), v.spO2Percent(), v.bloodGlucoseMgDl(), v.weightKg()};
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < names.length; i++) {
            if (vals[i] == null) continue;
            if (vals[i].isNaN() || vals[i].isInfinite()) throw new IllegalArgumentException(names[i] + " is not a finite number");
            if (sb.length() > 1) sb.append(',');
            sb.append('"').append(names[i]).append("\":").append(new java.math.BigDecimal(vals[i].toString()).stripTrailingZeros().toPlainString());
        }
        return sb.length() == 1 ? null : sb.append('}').toString();
    }

    // ---- canonical lines (version and created_at excluded) --------------------------------------------------------------
    static String wardIdentity(Ward w) { return String.join("|", "WARD-ID", w.id(), w.name(), w.category().db()); }
    static String wardLine(Ward w) { return String.join("|", "WARD", w.id(), w.name(), w.category().db(), String.valueOf(w.capacity())); }

    /** Skipped beds compare identity only: status and occupant legitimately move after the import. */
    static String bedIdentity(Bed b) { return String.join("|", "BED-ID", b.id(), b.wardId(), b.label()); }
    static String bedLine(Bed b) { return String.join("|", "BED", b.id(), b.wardId(), b.label(), b.status().db(), n(b.currentAdmissionId())); }

    static String admIdentity(Admission a) { return String.join("|", "ADM-ID", a.id(), a.patientId(), a.wardId(), a.bedId(), n(a.admittedAt())); }
    static String admLine(Admission a) {
        return String.join("|", "ADM", a.id(), a.patientId(), a.patientName(), a.wardId(), a.bedId(), n(a.admittedAt()), a.admittedBy(), a.admittedByActor(), a.provisionalDiagnosis(), a.status().db(),
                n(a.dischargedAt()), n(a.dischargedByActor()), n(a.summary()));
    }

    static String noteIdentity(NursingNote x) { return String.join("|", "NOTE-ID", x.id(), x.admissionId(), n(x.notedAt())); }
    static String noteLine(NursingNote x) {
        return String.join("|", "NOTE", x.id(), x.admissionId(), x.nurseName(), x.recordedByActor(), canonVitals(x.vitalsJson()), x.observation(), x.interventions(), n(x.notedAt()));
    }

    /** jsonb normalises spacing and key order on the way back, so both sides compare a canonical rendering. */
    private static String canonVitals(String json) {
        if (json == null) return "";
        return new java.util.TreeMap<>(parse(json)).toString();
    }

    private static Map<String, String> parse(String json) {
        Map<String, String> m = new HashMap<>();
        String body = json.trim();
        body = body.substring(1, body.length() - 1);
        for (String kv : body.split(",")) {
            if (kv.isBlank()) continue;
            String[] p = kv.split(":", 2);
            m.put(p[0].trim().replace("\"", ""), new java.math.BigDecimal(p[1].trim()).stripTrailingZeros().toPlainString());
        }
        return m;
    }
}
