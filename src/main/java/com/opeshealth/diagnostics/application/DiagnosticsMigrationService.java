package com.opeshealth.diagnostics.application;

import com.opeshealth.diagnostics.application.DiagnosticsException.Kind;
import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.diagnostics.domain.RadiologyStudy;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.opeshealth.platform.application.migration.Reconciliation.blank;
import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports the legacy lab orders ({@code state.labOrders}, TypeScript {@code LabOrderRequest}) and radiology studies ({@code state.radiologyStudies}). Admin only;
 * one tenant-scoped transaction; idempotent (an existing id is skipped, never overwritten); validating (a bad record is rejected with a reason and never aborts
 * the run); reconciled through {@link Reconciliation}; a dry run walks exactly the same checks as a real run, so the counts are identical.
 *
 * <p>Patients are resolved ONLY through {@link PatientDirectory} (patient_access public API) and must belong to the run's facility. Legacy ids, accession and
 * study numbers, status and timestamps are kept as they are. Deliberate mappings: the legacy state stores no token identity, so the requesting and performing
 * actors are the literal {@value #LEGACY_ACTOR} (display names are kept in their own columns) and the verifier column holds the legacy {@code verifiedBy} name; a
 * completed order must carry results, completion time and verifier (rejected otherwise: nothing is invented); {@code hasCritical} is derived from the stored result
 * flags exactly as a live recording does; a legacy cancellation wrote {@code "Order cancelled: <reason>"} into the interpretation, which is split back into
 * {@code cancel_reason}; the accession/study counters are raised past the highest imported number so new numbers cannot collide. A legacy radiology study has no
 * number, no patient name, no orderer and no completion time: its id IS the printed number ({@code RAD-YYYY-NNN}), the name comes from the patient record, the
 * orderer is {@value #LEGACY_ACTOR} and a completed study keeps an UNKNOWN completion time (null, D1059): the order time is never used as a stand-in, and the
 * run reports a WARNING counting them. {@code imageUrl} is not imported (warning). No domain event is raised per record.
 */
public class DiagnosticsMigrationService {
    public static final String MODULE = "diagnostics";
    public static final String LEGACY_ACTOR = "legacy-import";
    private static final Pattern NEW_ACC = Pattern.compile("^ACC-[A-Z0-9]{2,8}-\\d{4}-\\d{6}$");
    private static final Pattern NEW_RAD = Pattern.compile("^RAD-[A-Z0-9]{2,8}-\\d{4}-\\d{6}$");
    private static final Pattern NUMBER = Pattern.compile("^[A-Z]+-(\\d{4})-(\\d+)$");
    private static final String CANCEL_PREFIX = "Order cancelled: ";

    public record LegacyResult(String parameter, String value, String unit, String referenceRange, String flag) {}
    /** Not part of the legacy shape (specimen notes were folded into clinicalIndication); accepted when an export carries them, kept verbatim with their own author and time. */
    public record LegacyNote(String text, String notedBy, String notedAt) {}
    public record LegacyLabOrder(String id, String accessionNumber, String patientId, String patientName, String clinicNumber, String testCategory, String testName, String specimenType,
                                 String specimenStatus, String urgency, String clinicalIndication, String requestedBy, String requestedAt, String collectedAt, String receivedAt,
                                 String completedAt, String status, List<LegacyResult> results, String interpretation, String performedBy, String verifiedBy, List<LegacyNote> notes) {}
    public record LegacyRadiologyStudy(String id, String patientId, String type, String bodyPart, String orderedAt, String status, String findings, String interpretation, String imageUrl) {}
    /** The part of the legacy DatabaseState this importer reads; every other key is ignored. */
    public record LegacyExport(List<LegacyLabOrder> labOrders, List<LegacyRadiologyStudy> radiologyStudies) {}

    private final TenantScopedTransactions tx;
    private final DiagnosticsRepository repo;
    private final PatientDirectory patients;
    private final DiagnosticsEvents events;
    private final MigrationRuns runs;
    private final Clock clock;
    private final long accessionStart, studyStart;

    public DiagnosticsMigrationService(TenantScopedTransactions tx, DiagnosticsRepository repo, PatientDirectory patients, DiagnosticsEvents events, MigrationRuns runs, Clock clock,
                                       long accessionStart, long studyStart) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.runs = runs; this.clock = clock; this.accessionStart = accessionStart; this.studyStart = studyStart;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new DiagnosticsException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new DiagnosticsException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new DiagnosticsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyLabOrder> labs = nz(export == null ? null : export.labOrders());
        List<LegacyRadiologyStudy> studies = nz(export == null ? null : export.radiologyStudies());
        try {
            Reconciliation.checkSizes(labs, studies);
        } catch (IllegalArgumentException e) {
            throw new DiagnosticsException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Run r = new Run(ctx, facilityId, dryRun);
            List<Reconciliation.EntityReport> all = List.of(labOrders(r, labs), studies(r, studies));
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all), r.warnings);
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "diagnostics.migration.completed",
                        "{\"runId\":\"" + runId + "\",\"labOrders\":" + all.get(0).imported() + ",\"radiologyStudies\":" + all.get(1).imported() + "}");
            }
            return report;
        });
    }

    private final class Run {
        final TenantContext ctx;
        final String facility;
        final boolean dryRun;
        final Map<String, Optional<PatientSummary>> patientCache = new HashMap<>();
        final List<String> warnings = new ArrayList<>();

        Run(TenantContext ctx, String facility, boolean dryRun) { this.ctx = ctx; this.facility = facility; this.dryRun = dryRun; }

        PatientSummary patient(String patientId) {
            if (patientId == null || patientId.isBlank()) throw new IllegalArgumentException("patientId is required");
            PatientSummary s = patientCache.computeIfAbsent(patientId, id -> patients.find(ctx, id)).orElseThrow(() -> new IllegalArgumentException("unknown patient " + patientId));
            if (!facility.equals(s.facilityId())) throw new IllegalArgumentException("patient " + patientId + " is registered in another facility");
            return s;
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

    private static Instant optInstant(String s, String field) { return s == null || s.isBlank() ? null : instant(s, field); }

    private static <E> E enumOf(String v, java.util.function.Function<String, E> f, String field) {
        if (v == null || v.isBlank()) throw new IllegalArgumentException(field + " is required");
        try { return f.apply(v.trim()); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("invalid " + field + " '" + v + "'"); }
    }

    /** Highest printed number per year, so the counter can be raised past it. */
    private static void track(Map<Integer, Long> max, String number) {
        Matcher m = NUMBER.matcher(number);
        if (m.matches()) max.merge(Integer.parseInt(m.group(1)), Long.parseLong(m.group(2)), Math::max);
    }

    // ---- lab orders -----------------------------------------------------------------------------------------------------
    private Reconciliation.EntityReport labOrders(Run r, List<LegacyLabOrder> src) {
        EntityRun er = new EntityRun("labOrders", src.size());
        Set<String> ids = new HashSet<>(), accessions = new HashSet<>();
        Map<Integer, Long> max = new java.util.HashMap<>();
        for (LegacyLabOrder ll : src) {
            String id = ll == null ? null : ll.id();
            try {
                LabOrder o = toLab(r, ll);
                if (ids.contains(o.id())) { er.skip(labIdentity(o), labIdentity(o)); continue; }
                Optional<LabOrder> existing = repo.findLab(r.ctx.tenantId(), o.id(), false);
                if (existing.isPresent()) {
                    if (!r.facility.equals(existing.get().facilityId())) throw new IllegalArgumentException("id already used by an order of another facility");
                    ids.add(o.id());
                    er.skip(labIdentity(o), labIdentity(existing.get()));
                    continue;
                }
                Optional<LabOrder> sameAcc = repo.findLabByAccession(r.ctx.tenantId(), r.facility, o.accessionNumber());
                if (NEW_ACC.matcher(o.accessionNumber()).matches()) throw new IllegalArgumentException("a legacy accession number must not look like a new ACC-{SITE}-{YYYY}-{NNNNNN} identifier");
                if (accessions.contains(o.accessionNumber()) || sameAcc.isPresent()) throw new IllegalArgumentException("accession number " + o.accessionNumber() + " already belongs to another order");
                ids.add(o.id());
                accessions.add(o.accessionNumber());
                track(max, o.accessionNumber());
                if (r.dryRun) { er.imported(labLine(o), labLine(o)); continue; }
                repo.importLab(r.ctx.tenantId(), o);
                er.imported(labLine(o), labLine(repo.findLab(r.ctx.tenantId(), o.id(), false).orElseThrow()));
            } catch (RuntimeException e) {
                er.reject(id, e.getMessage());
            }
        }
        if (!r.dryRun) max.forEach((year, hi) -> repo.raiseSequence(r.ctx.tenantId(), r.facility, "accession", year, accessionStart, hi + 1));
        return er.finish();
    }

    private LabOrder toLab(Run r, LegacyLabOrder l) {
        if (l == null) throw new IllegalArgumentException("empty record");
        validId(l.id());
        required(l.accessionNumber(), "accessionNumber"); len(l.accessionNumber(), 40, "accessionNumber");
        required(l.patientName(), "patientName"); len(l.patientName(), 200, "patientName");
        required(l.clinicNumber(), "clinicNumber"); len(l.clinicNumber(), 40, "clinicNumber");
        required(l.testName(), "testName"); len(l.testName(), 200, "testName");
        required(l.requestedBy(), "requestedBy"); len(l.requestedBy(), 200, "requestedBy");
        len(l.performedBy(), 200, "performedBy"); len(l.verifiedBy(), 120, "verifiedBy");
        r.patient(l.patientId());
        LabOrder.Category cat = enumOf(l.testCategory(), LabOrder.Category::fromDb, "testCategory");
        LabOrder.SpecimenType spec = enumOf(l.specimenType(), LabOrder.SpecimenType::fromDb, "specimenType");
        LabOrder.SpecimenStatus ss = enumOf(l.specimenStatus(), LabOrder.SpecimenStatus::fromDb, "specimenStatus");
        LabOrder.Urgency urg = enumOf(l.urgency(), LabOrder.Urgency::fromDb, "urgency");
        LabOrder.Status st = enumOf(l.status(), LabOrder.Status::fromDb, "status");
        Instant requested = instant(l.requestedAt(), "requestedAt"), collected = optInstant(l.collectedAt(), "collectedAt"), received = optInstant(l.receivedAt(), "receivedAt"),
                completed = optInstant(l.completedAt(), "completedAt");
        List<LabOrder.Result> results = new ArrayList<>();
        for (LegacyResult x : nz(l.results())) {
            if (x == null) throw new IllegalArgumentException("empty result line");
            len(x.parameter(), 200, "result parameter"); len(x.value(), 200, "result value"); len(x.unit(), 60, "result unit"); len(x.referenceRange(), 120, "result referenceRange");
            results.add(new LabOrder.Result(x.parameter(), x.value(), x.unit(), x.referenceRange(), x.flag() == null || x.flag().isBlank() ? null : enumOf(x.flag(), LabOrder.Flag::fromDb, "result flag")));
        }
        List<LabOrder.Note> notes = new ArrayList<>();
        for (LegacyNote x : nz(l.notes())) {
            if (x == null) throw new IllegalArgumentException("empty note");
            required(x.text(), "note text"); len(x.text(), 1000, "note text"); required(x.notedBy(), "note notedBy"); len(x.notedBy(), 120, "note notedBy");
            notes.add(new LabOrder.Note(x.text(), x.notedBy(), instant(x.notedAt(), "note notedAt")));
        }
        if (completed != null && completed.isBefore(requested)) throw new IllegalArgumentException("completedAt is before requestedAt");
        if (st == LabOrder.Status.COMPLETED) {
            if (completed == null) throw new IllegalArgumentException("a completed order needs completedAt");
            if (results.isEmpty()) throw new IllegalArgumentException("a completed order needs at least one result");
            if (blank(l.verifiedBy()) == null) throw new IllegalArgumentException("a completed order needs verifiedBy");
            if (ss != LabOrder.SpecimenStatus.COMPLETED) throw new IllegalArgumentException("a completed order must have specimenStatus completed");
        } else {
            if (completed != null) throw new IllegalArgumentException("completedAt is set but the order is " + st.db());
            if (!results.isEmpty()) throw new IllegalArgumentException("results present on an order that is " + st.db());
        }
        String interp = blank(l.interpretation()), cancelReason = null;
        if (st == LabOrder.Status.CANCELLED) {
            if (ss != LabOrder.SpecimenStatus.REJECTED) throw new IllegalArgumentException("a cancelled order must have specimenStatus rejected");
            if (interp != null && interp.startsWith(CANCEL_PREFIX)) {
                cancelReason = blank(interp.substring(CANCEL_PREFIX.length()));
                len(cancelReason, 500, "cancel reason");
                interp = null;
            }
        }
        boolean critical = results.stream().anyMatch(x -> x.flag() == LabOrder.Flag.CRITICAL);
        return new LabOrder(l.id(), r.facility, l.accessionNumber().trim(), l.patientId(), l.patientName(), l.clinicNumber(), cat, l.testName(), spec, ss, urg, l.clinicalIndication(), l.requestedBy(),
                LEGACY_ACTOR, requested, collected, received, completed, st, results, interp, blank(l.performedBy()), blank(l.performedBy()) == null ? null : LEGACY_ACTOR, blank(l.verifiedBy()), critical,
                cancelReason, notes, 1);
    }

    // ---- radiology ------------------------------------------------------------------------------------------------------
    private Reconciliation.EntityReport studies(Run r, List<LegacyRadiologyStudy> src) {
        EntityRun er = new EntityRun("radiologyStudies", src.size());
        Set<String> ids = new HashSet<>();
        Map<Integer, Long> max = new java.util.HashMap<>();
        int fallbackCompletion = 0, images = 0;
        for (LegacyRadiologyStudy ls : src) {
            String id = ls == null ? null : ls.id();
            try {
                RadiologyStudy s = toStudy(r, ls);
                if (ids.contains(s.id())) { er.skip(studyIdentity(s), studyIdentity(s)); continue; }
                Optional<RadiologyStudy> existing = repo.findStudy(r.ctx.tenantId(), s.id(), false);
                if (existing.isPresent()) {
                    if (!r.facility.equals(existing.get().facilityId())) throw new IllegalArgumentException("id already used by a study of another facility");
                    ids.add(s.id());
                    er.skip(studyIdentity(s), studyIdentity(existing.get()));
                    continue;
                }
                if (repo.findStudyByNumber(r.ctx.tenantId(), r.facility, s.studyNumber()).isPresent()) throw new IllegalArgumentException("study number " + s.studyNumber() + " already belongs to another study");
                ids.add(s.id());
                track(max, s.studyNumber());
                if (s.status() == RadiologyStudy.Status.COMPLETED) fallbackCompletion++;
                if (blank(ls.imageUrl()) != null) images++;
                if (r.dryRun) { er.imported(studyLine(s), studyLine(s)); continue; }
                repo.importStudy(r.ctx.tenantId(), s);
                er.imported(studyLine(s), studyLine(repo.findStudy(r.ctx.tenantId(), s.id(), false).orElseThrow()));
            } catch (RuntimeException e) {
                er.reject(id, e.getMessage());
            }
        }
        if (!r.dryRun) max.forEach((year, hi) -> repo.raiseSequence(r.ctx.tenantId(), r.facility, "radiology", year, studyStart, hi + 1));
        if (fallbackCompletion > 0) r.warnings.add(fallbackCompletion + " completed radiology stud" + (fallbackCompletion == 1 ? "y has" : "ies have") + " no legacy completion time: completedAt is UNKNOWN (null); the order time is not used as a stand-in");
        if (images > 0) r.warnings.add(images + " radiology stud" + (images == 1 ? "y has" : "ies have") + " an imageUrl, which is not imported");
        return er.finish();
    }

    private RadiologyStudy toStudy(Run r, LegacyRadiologyStudy s) {
        if (s == null) throw new IllegalArgumentException("empty record");
        validId(s.id());
        len(s.id(), 40, "id");
        required(s.bodyPart(), "bodyPart"); len(s.bodyPart(), 200, "bodyPart");
        PatientSummary p = r.patient(s.patientId());
        RadiologyStudy.Type type = enumOf(s.type(), RadiologyStudy.Type::fromDb, "type");
        RadiologyStudy.Status st = enumOf(s.status(), RadiologyStudy.Status::fromDb, "status");
        Instant ordered = instant(s.orderedAt(), "orderedAt");
        String findings = blank(s.findings()), interp = blank(s.interpretation());
        if (st == RadiologyStudy.Status.COMPLETED && (findings == null || interp == null)) throw new IllegalArgumentException("a completed study needs findings and interpretation");
        boolean done = st == RadiologyStudy.Status.COMPLETED;
        if (NEW_RAD.matcher(s.id()).matches()) throw new IllegalArgumentException("a legacy study number must not look like a new RAD-{SITE}-{YYYY}-{NNNNNN} identifier");
        return new RadiologyStudy(s.id(), r.facility, s.id(), p.id(), p.fullName(), type, s.bodyPart(), ordered, LEGACY_ACTOR, st, findings, interp, done ? LEGACY_ACTOR : null, null, 1);   // D1059: completion time UNKNOWN (null)
    }

    // ---- canonical lines (version and created_at are excluded: they are not part of the legacy record) -------------------
    /** Skipped records compare identity only: status and results legitimately move after the import. */
    static String labIdentity(LabOrder o) { return String.join("|", "LAB-ID", o.id(), o.accessionNumber(), o.patientId(), o.testName(), n(o.requestedAt())); }

    static String labLine(LabOrder o) {
        StringBuilder res = new StringBuilder(), notes = new StringBuilder();
        o.results().forEach(x -> res.append(x.parameter()).append('~').append(x.value()).append('~').append(x.unit()).append('~').append(x.referenceRange()).append('~').append(x.flag() == null ? "" : x.flag().db()).append(';'));
        o.notes().forEach(x -> notes.append(x.text()).append('~').append(x.notedBy()).append('~').append(x.notedAt()).append(';'));
        return String.join("|", "LAB", o.id(), o.accessionNumber(), o.patientId(), o.patientName(), o.clinicNumber(), o.category().db(), o.testName(), o.specimenType().db(), o.specimenStatus().db(),
                o.urgency().db(), n(o.clinicalIndication()), o.requestedBy(), o.requestedByActor(), n(o.requestedAt()), n(o.collectedAt()), n(o.receivedAt()), n(o.completedAt()), o.status().db(),
                n(o.interpretation()), n(o.performedBy()), n(o.performedByActor()), n(o.verifiedByActor()), String.valueOf(o.hasCritical()), n(o.cancelReason()), res.toString(), notes.toString());
    }

    static String studyIdentity(RadiologyStudy s) { return String.join("|", "RAD-ID", s.id(), s.studyNumber(), s.patientId(), s.type().db(), s.bodyPart(), n(s.orderedAt())); }

    static String studyLine(RadiologyStudy s) {
        return String.join("|", "RAD", s.id(), s.studyNumber(), s.patientId(), s.patientName(), s.type().db(), s.bodyPart(), n(s.orderedAt()), s.orderedByActor(), s.status().db(), n(s.findings()),
                n(s.interpretation()), n(s.completedByActor()), n(s.completedAt()));
    }
}
