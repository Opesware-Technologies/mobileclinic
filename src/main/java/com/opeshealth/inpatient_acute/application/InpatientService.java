package com.opeshealth.inpatient_acute.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.inpatient_acute.application.InpatientException.Kind;
import com.opeshealth.inpatient_acute.application.InpatientRepository.Page;
import com.opeshealth.inpatient_acute.domain.Inpatient.*;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.EntitlementLimits;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

/** Wards, beds, admissions and nursing notes. Roles are placeholders (D35): configure wards/beds = admin; admit/discharge/notes/clean = clinician|admin; read = admin|clinician|saas_admin. */
public class InpatientService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public InpatientService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    /** Plan limits (D360-D369); {@link EntitlementLimits#NONE} unless wired by the module configuration. */
    private EntitlementLimits entitlements = EntitlementLimits.NONE;

    /** Wires the plan limits (only a configured max-beds is enforced). Returns this service. */
    public InpatientService withEntitlements(EntitlementLimits entitlements) {
        this.entitlements = java.util.Objects.requireNonNull(entitlements, "entitlements");
        return this;
    }

    /** W3 bed controls (D1062-D1068); null (or the gate OFF) = exactly the behaviour before. */
    private InpatientControlsService controls;

    /** Wires the W3 inpatient bed controls. Returns this service. */
    public InpatientService withControls(InpatientControlsService controls) { this.controls = controls; return this; }

    private boolean controlsOn(TenantContext ctx) { return controls != null && controls.on(ctx); }

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WORK_ROLES = Set.of("clinician", "admin");
    public static final Set<String> CONFIG_ROLES = Set.of("admin");
    /** Nurse audit (X1): the ward nurse reads wards, beds, admissions and nursing notes and records the bedside round; admit, discharge and bed clean stay WORK_ROLES.
     *  feat/rbac-tightening: + ward_nurse (same as triage_nurse outside the triage desk). */
    public static final Set<String> WARD_READ_ROLES = Set.of("admin", "clinician", "saas_admin", "triage_nurse", "ward_nurse");
    /** feat/rbac-tightening: bedside nursing notes are clinical content: routine readers without admin (an admin only via break-glass); the nurse audit (X1) keeps the
     *  nurses as readers and writers (the bedside round), so the integration keeps triage_nurse and ward_nurse on both. */
    public static final Set<String> NOTE_READ_ROLES = Set.of("clinician", "saas_admin", "triage_nurse", "ward_nurse");
    public static final Set<String> NOTE_WRITE_ROLES = Set.of("clinician", "triage_nurse", "ward_nurse");
    private com.opeshealth.platform.application.access.ClinicalAccessPolicy access = com.opeshealth.platform.application.access.ClinicalAccessPolicy.ROUTINE_ONLY;
    public InpatientService withClinicalAccess(com.opeshealth.platform.application.access.ClinicalAccessPolicy p) { this.access = java.util.Objects.requireNonNull(p, "access"); return this; }

    public record AdmitInput(String patientId, String bedId, String wardId, String provisionalDiagnosis, String admittedBy) {}
    public record NoteInput(String admissionId, String nurseName, String vitalsJson, String observation, String interventions) {}

    private final TenantScopedTransactions tx;
    private final InpatientRepository repo;
    private final PatientDirectory patients;
    private final InpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public InpatientService(TenantScopedTransactions tx, InpatientRepository repo, PatientDirectory patients, InpatientEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    // ---- configuration ----------------------------------------------------------------------------------------------------
    public Ward createWard(TenantContext ctx, String facilityId, String name, WardCategory category, int capacity) {
        requireRole(ctx, CONFIG_ROLES);
        requireFacility(ctx, facilityId);
        return tx.execute(ctx, () -> {
            Ward w = valid(() -> new Ward(UUID.randomUUID().toString(), facilityId, name, category, capacity, 1));
            repo.insertWard(ctx.tenantId(), w);
            return w;
        });
    }

    public Bed addBed(TenantContext ctx, String wardId, String label) {
        requireRole(ctx, CONFIG_ROLES);
        return tx.execute(ctx, () -> {
            Ward w = repo.findWard(ctx.tenantId(), wardId).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "ward not found"));
            requireFacility(ctx, w.facilityId());
            if (controlsOn(ctx)) controls.guardAddBed(ctx, w);
            Bed b = valid(() -> new Bed(UUID.randomUUID().toString(), w.facilityId(), w.id(), label, BedStatus.AVAILABLE, null, 1));
            Long maxBeds = entitlements.current().maxBeds();
            if (maxBeds != null) EntitlementLimits.requireRoomForOne("beds", maxBeds, repo.countBeds(ctx.tenantId()));
            repo.insertBed(ctx.tenantId(), b);
            return b;
        });
    }

    public Page<Ward> wards(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx, WARD_READ_ROLES);
        return tx.execute(ctx, () -> repo.wards(ctx.tenantId(), ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    /** The distinct ward categories (lower-case, e.g. icu) of the wards the caller may see; used by the pricing-readiness check of revenue_cycle (a ward category needs a priced bed tariff). No domain type leaves this package. */
    public java.util.List<String> wardCategories(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            java.util.Set<String> out = new java.util.TreeSet<>();
            String cursor = null;
            do {
                var page = repo.wards(ctx.tenantId(), ctx.allowedFacilityIds(), cursor, 200);
                page.items().forEach(w -> out.add(w.category().db()));
                cursor = page.nextCursor();
            } while (cursor != null);
            return new java.util.ArrayList<>(out);
        });
    }

    public Page<Bed> beds(TenantContext ctx, String wardId, BedStatus status, String cursor, int limit) {
        requireRole(ctx, WARD_READ_ROLES);
        return tx.execute(ctx, () -> repo.beds(ctx.tenantId(), wardId, status, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    /** The part of an admission other modules may see (no domain type leaves this package). */
    public record AdmissionRef(String admissionId, String patientId, String wardId, String bedId) {}

    /** Same as {@link #admit} (same role check, bed, event, audit and idempotency) but answers the application-level reference; used by hospital_operations' bed check-in (D765). */
    public AdmissionRef admitToBed(TenantContext ctx, AdmitInput in, String idempotencyKey) {
        var a = admit(ctx, in, idempotencyKey);
        return new AdmissionRef(a.id(), a.patientId(), a.wardId(), a.bedId());
    }

    // ---- admissions -------------------------------------------------------------------------------------------------------
    public Admission admit(TenantContext ctx, AdmitInput in, String idempotencyKey) {
        requireRole(ctx, WORK_ROLES);
        boolean w3 = controlsOn(ctx);
        if (w3) requireRole(ctx, InpatientControlsService.ADMIT_ROLES);                  // D1062: a clinician authorises an admission; an administrator never does
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("admission|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new InpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.findAdmission(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
                }
            }
            PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "patient not found"));
            Bed bed0 = repo.findBed(ctx.tenantId(), in.bedId(), true).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "bed not found"));
            requireFacility(ctx, bed0.facilityId());
            final Bed bed = w3 ? controls.prepareAdmission(ctx, pt, bed0) : bed0;       // D1062-D1066: one active admission, signed census, ward capacity, reservations
            if (in.wardId() != null && !in.wardId().equals(bed.wardId())) throw new InpatientException(Kind.INVALID, "bed does not belong to the given ward");
            String id = UUID.randomUUID().toString();
            Bed taken = valid(() -> bed.occupiedBy(id));
            Admission a = valid(() -> new Admission(id, bed.facilityId(), pt.id(), pt.fullName(), bed.wardId(), bed.id(), now(), blank(in.admittedBy()) ? ctx.actorId() : in.admittedBy(), ctx.actorId(),
                    in.provisionalDiagnosis(), AdmissionStatus.ADMITTED, null, null, null, 1));
            repo.insertAdmission(ctx.tenantId(), a);
            if (!repo.saveBed(ctx.tenantId(), bed, taken)) throw new InpatientException(Kind.VERSION_CONFLICT, "bed changed concurrently");
            events.publish(ctx, a.facilityId(), id, "admission", "inpatient_acute.admission.admitted", "{\"admissionId\":\"" + id + "\",\"patientId\":\"" + pt.id() + "\",\"bedId\":\"" + bed.id() + "\",\"wardId\":\"" + bed.wardId() + "\",\"wardCategory\":\"" + wardCategory(ctx, bed.wardId()) + "\",\"admittedAt\":\"" + a.admittedAt() + "\"}");
            audit.record(ctx, a.facilityId(), "CREATE_ENCOUNTER", id, "Admitted inpatient, admission " + id);
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, id);
            return a;
        });
    }

    /** Ward category of the bed's ward for the admitted event (the bed-day charge uses it to choose the clinic's bed catalogue item); empty when the ward is unknown. */
    private String wardCategory(TenantContext ctx, String wardId) {
        return repo.findWard(ctx.tenantId(), wardId).map(w -> w.category().db()).orElse("");
    }

    public Admission discharge(TenantContext ctx, String admissionId, String summary) {
        requireRole(ctx, WORK_ROLES);
        if (controlsOn(ctx)) throw new InpatientException(Kind.INVALID, "with the bed controls on, a patient is discharged through POST /admissions/{id}/structured-discharge with the full signed summary");
        return tx.execute(ctx, () -> {
            Admission before = loadAdmission(ctx, admissionId, true);
            Admission after = valid(() -> before.discharged(summary, ctx.actorId(), now()));
            if (!repo.saveAdmission(ctx.tenantId(), before, after)) throw new InpatientException(Kind.VERSION_CONFLICT, "version mismatch");
            repo.findBed(ctx.tenantId(), before.bedId(), true).ifPresent(b -> {
                if (admissionId.equals(b.currentAdmissionId())) repo.saveBed(ctx.tenantId(), b, b.released());
            });
            if (controls != null) controls.recordFreeTextSummary(ctx, after, summary);     // the discharge summary is a signed record on every path, not only the structured one
            events.publish(ctx, after.facilityId(), admissionId, "admission", "inpatient_acute.admission.discharged", "{\"admissionId\":\"" + admissionId + "\",\"patientId\":\"" + after.patientId() + "\",\"admittedAt\":\"" + after.admittedAt() + "\",\"dischargedAt\":\"" + after.dischargedAt() + "\"}");
            audit.record(ctx, after.facilityId(), "UPDATE_PATIENT", admissionId, "Discharged inpatient, admission " + admissionId);
            return loadAdmission(ctx, admissionId, false);
        });
    }

    public Bed markBedClean(TenantContext ctx, String bedId) {
        boolean w3 = controlsOn(ctx);
        requireRole(ctx, w3 ? InpatientControlsService.ADMIT_ROLES : WORK_ROLES);          // D1062: an existing route is only ever narrowed (an administrator does not clean beds under the controls); nurses use the new bed routes
        return tx.execute(ctx, () -> {
            Bed before0 = repo.findBed(ctx.tenantId(), bedId, true).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "bed not found"));
            requireFacility(ctx, before0.facilityId());
            Bed before = w3 ? controls.prepareCleaning(ctx, before0) : before0;
            Bed after = valid(before::cleaned);
            if (!repo.saveBed(ctx.tenantId(), before, after)) throw new InpatientException(Kind.VERSION_CONFLICT, "version mismatch");
            return repo.findBed(ctx.tenantId(), bedId, false).orElseThrow();
        });
    }

    public Admission getAdmission(TenantContext ctx, String id) {
        requireRole(ctx, WARD_READ_ROLES);
        return tx.execute(ctx, () -> loadAdmission(ctx, id, false));
    }

    public Page<Admission> admissions(TenantContext ctx, String patientId, AdmissionStatus status, String cursor, int limit) {
        requireRole(ctx, WARD_READ_ROLES);
        return tx.execute(ctx, () -> repo.admissions(ctx.tenantId(), patientId, status, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    // ---- nursing notes ----------------------------------------------------------------------------------------------------
    public NursingNote addNote(TenantContext ctx, NoteInput in) { return addNote(ctx, in, null); }

    /** Notes are append-only. With an idempotency key (offline sync passes the sync record id) a retry returns the original note instead of appending a second one. */
    public NursingNote addNote(TenantContext ctx, NoteInput in, String idempotencyKey) {
        access.routineOnly(ctx, NOTE_WRITE_ROLES, () -> new InpatientException(InpatientException.Kind.FORBIDDEN, "role not permitted"));   // feat/rbac-tightening: a clinical write; break-glass never opens a write
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("nursing-note|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new InpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.findNote(ctx.tenantId(), prior.get().resultId()).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
                }
            }
            Admission a = loadAdmission(ctx, in.admissionId(), false);
            // nurse audit: the author is always the authenticated actor (recordedByActor, never taken from the body); the body nurseName is only an optional display label
            NursingNote n = valid(() -> new NursingNote(UUID.randomUUID().toString(), a.facilityId(), a.id(), blank(in.nurseName()) ? ctx.actorId() : in.nurseName().trim(), ctx.actorId(), in.vitalsJson(),
                    in.observation(), in.interventions(), now()));
            repo.insertNote(ctx.tenantId(), n);
            audit.record(ctx, n.facilityId(), "CREATE_ENCOUNTER", n.id(), "Recorded bedside nursing round " + n.id() + " for admission " + a.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, n.id());
            return n;
        });
    }

    public Page<NursingNote> notes(TenantContext ctx, String admissionId, String cursor, int limit) {
        var a = access.gate(ctx, NOTE_READ_ROLES, () -> new InpatientException(InpatientException.Kind.FORBIDDEN, "role not permitted"));
        return tx.execute(ctx, () -> {
            Admission adm = loadAdmission(ctx, admissionId, false);
            access.check(ctx, a, adm.patientId(), adm.facilityId(), "nursing_notes", adm.id());
            return repo.notes(ctx.tenantId(), admissionId, cursor, bounded(limit));
        });
    }

    // ---- critical-care flowsheet (D420) -----------------------------------------------------------------------------------
    /** Raw wire values: parsed AFTER the role check so a refused role never sees a validation error. */
    public record FlowsheetInput(String unitType, String bedCode, String patientId, Integer sofaScore, Integer apacheIiScore, Integer rassSedationScore, String ventilatorMode, Integer fio2Pct, Double peepCmH2o,
                                 Boolean nicuPhototherapyActive, Boolean kangarooMotherCare, Integer fluidBalanceMl24h) {}

    /** Appends one flowsheet entry (append-only). The patient name is read from patient_access, never taken from the client; the author and time are the server's. Idempotent on the key. */
    public Flowsheet recordFlowsheet(TenantContext ctx, FlowsheetInput in, String idempotencyKey) {
        requireRole(ctx, WORK_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new InpatientException(Kind.INVALID, "Idempotency-Key header is required");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("icu-flowsheet|" + in);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new InpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                { var replayed = repo.findFlowsheet(ctx.tenantId(), prior.get().resultId()).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
            }
            UnitType unit = parseEnum(in.unitType(), UnitType::fromDb, "unit type");
            VentilatorMode mode = parseEnum(in.ventilatorMode(), VentilatorMode::fromDb, "ventilator mode");
            if (in.sofaScore() == null || in.apacheIiScore() == null || in.rassSedationScore() == null || in.fio2Pct() == null || in.peepCmH2o() == null || in.fluidBalanceMl24h() == null)
                throw new InpatientException(Kind.INVALID, "sofaScore, apacheIiScore, rassSedationScore, fio2Pct, peepCmH2o and fluidBalanceMl24h are required");
            PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "patient not found"));
            requireFacility(ctx, pt.facilityId());
            Flowsheet f = valid(() -> new Flowsheet(UUID.randomUUID().toString(), pt.facilityId(), unit, in.bedCode(), pt.id(), pt.fullName(), in.sofaScore(), in.apacheIiScore(), in.rassSedationScore(), mode,
                    in.fio2Pct(), in.peepCmH2o(), Boolean.TRUE.equals(in.nicuPhototherapyActive()), Boolean.TRUE.equals(in.kangarooMotherCare()), in.fluidBalanceMl24h(), ctx.actorId(), now()));
            repo.insertFlowsheet(ctx.tenantId(), f);
            events.publish(ctx, f.facilityId(), f.id(), "icu_flowsheet", "inpatient_acute.icu_flowsheet.recorded", "{\"flowsheetId\":\"" + f.id() + "\",\"patientId\":\"" + pt.id() + "\",\"unitType\":\"" + unit.db() + "\"}");
            audit.record(ctx, f.facilityId(), "CREATE_ENCOUNTER", f.id(), "Recorded " + unit.db() + " flowsheet " + f.id());
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, f.id());
            return f;
        });
    }

    public Flowsheet getFlowsheet(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Flowsheet f = repo.findFlowsheet(ctx.tenantId(), id).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "flowsheet not found"));
            requireFacility(ctx, f.facilityId());
            return f;
        });
    }

    public Page<Flowsheet> flowsheets(TenantContext ctx, String patientId, String unitType, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        UnitType unit = unitType == null ? null : parseEnum(unitType, UnitType::fromDb, "unit type");
        return tx.execute(ctx, () -> repo.flowsheets(ctx.tenantId(), patientId, unit, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    private static <E> E parseEnum(String v, java.util.function.Function<String, E> f, String what) {
        if (v == null) throw new InpatientException(Kind.INVALID, what + " is required");
        try { return f.apply(v); } catch (IllegalArgumentException e) { throw new InpatientException(Kind.INVALID, "invalid " + what); }
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------
    private Admission loadAdmission(TenantContext ctx, String id, boolean forUpdate) {
        Admission a = repo.findAdmission(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "admission not found"));
        requireFacility(ctx, a.facilityId());
        return a;
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (InpatientValidationException e) {
            throw new InpatientException(Kind.INVALID, e.getMessage());
        }
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new InpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new InpatientException(Kind.FORBIDDEN, "role not permitted");
    }
}
