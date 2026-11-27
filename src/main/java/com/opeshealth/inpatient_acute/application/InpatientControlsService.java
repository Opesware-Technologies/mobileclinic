package com.opeshealth.inpatient_acute.application;

import com.opeshealth.inpatient_acute.application.InpatientException.Kind;
import com.opeshealth.inpatient_acute.application.W3InpatientRepository.*;
import com.opeshealth.inpatient_acute.domain.Inpatient.*;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.W3Gates;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.domain.W3Gate;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Inpatient bed controls (W3 Q-C13, D1062-D1068), all behind the per-tenant gate {@code inpatient_bed_controls} (default OFF; with the gate OFF {@link InpatientService} behaves as before):
 * one active admission per patient (atomic: serialised per patient), one patient per bed, no occupancy above the ward capacity the clinic recorded, a signed ward and bed census before
 * any admission, atomic bed transfers on the SAME admission, reservations that always expire, and a structured signed discharge summary. Roles: a clinician admits and discharges; a clinician
 * or a nurse (triage_nurse) assigns, transfers, reserves and cleans beds; an administrator only configures wards and beds. Role first, then the gate, then the body.
 */
public class InpatientControlsService {
    public static final Set<String> ADMIT_ROLES = Set.of("clinician");
    public static final Set<String> BED_ROLES = Set.of("clinician", "triage_nurse", "ward_nurse");
    public static final Set<String> CENSUS_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin", "triage_nurse", "ward_nurse");

    public record DischargeInput(String diagnosis, String course, String medicationReconciliation, String procedures, String condition, String followUp, String referrals, String alerts, Boolean signed) {}
    public record CensusStatus(String facilityId, boolean signed, boolean current, String reference, String signedBy, Instant signedAt, List<WardCount> wards, List<String> problems) {}
    public record WardCount(String wardId, String name, int capacity, int beds, int occupied) {}

    private final TenantScopedTransactions tx;
    private final InpatientRepository repo;
    private final W3InpatientRepository w3;
    private final PatientDirectory patients;
    private final InpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final W3Gates gates;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public InpatientControlsService(TenantScopedTransactions tx, InpatientRepository repo, W3InpatientRepository w3, PatientDirectory patients, InpatientEvents events, IdempotencyKeys idempotency, W3Gates gates, Clock clock) {
        this.tx = tx; this.repo = repo; this.w3 = w3; this.patients = patients; this.events = events; this.idempotency = idempotency; this.gates = gates; this.clock = clock;
    }

    public InpatientControlsService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a, "audit"); return this; }

    public boolean on(TenantContext ctx) { return gates.isOn(ctx, W3Gate.INPATIENT_BED_CONTROLS); }

    /** Role first, then the tenant gate; controllers call this before they read a body. */
    public void requireWriter(TenantContext ctx, Set<String> roles) {
        requireRole(ctx, roles);
        gates.require(ctx, W3Gate.INPATIENT_BED_CONTROLS);
    }

    public void requireReader(TenantContext ctx) { requireWriter(ctx, READ_ROLES); }

    /** feat/rbac-tightening: the structured discharge summary is clinical content: READ_ROLES without admin; an admin only via break-glass. */
    public static final Set<String> CLINICAL_READ_ROLES = READ_ROLES.stream().filter(r -> !"admin".equals(r)).collect(java.util.stream.Collectors.toUnmodifiableSet());
    private com.opeshealth.platform.application.access.ClinicalAccessPolicy access = com.opeshealth.platform.application.access.ClinicalAccessPolicy.ROUTINE_ONLY;
    public InpatientControlsService withClinicalAccess(com.opeshealth.platform.application.access.ClinicalAccessPolicy p) { this.access = java.util.Objects.requireNonNull(p, "access"); return this; }

    // ---- hooks used by InpatientService while the gate is ON ----------------------------------------------------------------
    /** Checks everything an admission needs and returns the (available) bed to occupy. Runs inside the admission's transaction. */
    Bed prepareAdmission(TenantContext ctx, PatientSummary pt, Bed bed) {
        w3.lockPatient(ctx.tenantId(), pt.id());
        int max = w3.maxActivePerPatient(ctx.tenantId(), bed.facilityId());          // facility policy, default 1; past (discharged) admissions never count: readmission is allowed
        if (w3.activeAdmissionCount(ctx.tenantId(), pt.id()) >= max) throw new InpatientException(Kind.VERSION_CONFLICT, "the patient already has " + max + " active admission(s), the facility limit; use a transfer");
        requireCensus(ctx, bed.facilityId());
        Bed b = takeOverReservation(ctx, bed, pt.id());
        requireCapacity(ctx, b.wardId());
        return b;
    }

    /** A bed cannot be added above the ward capacity the clinic recorded. */
    void guardAddBed(TenantContext ctx, Ward ward) {
        if (ward.capacity() > 0 && w3.bedsInWard(ctx.tenantId(), ward.id()) >= ward.capacity())
            throw new InpatientException(Kind.VERSION_CONFLICT, "the ward already has " + ward.capacity() + " beds, its recorded capacity");
    }

    /** Cleaning is refused for a reserved bed (cancel the reservation instead), after lapsed reservations are expired. */
    Bed prepareCleaning(TenantContext ctx, Bed bed) {
        Bed b = expireIfLapsed(ctx, bed);
        if (b.status() == BedStatus.RESERVED) throw new InpatientException(Kind.INVALID, "the bed is reserved; cancel the reservation instead");
        return b;
    }

    // ---- admission policy ---------------------------------------------------------------------------------------------------
    public int admissionPolicy(TenantContext ctx, String facilityId) {
        requireReader(ctx);
        requireFacility(ctx, facilityId);
        return tx.execute(ctx, () -> w3.maxActivePerPatient(ctx.tenantId(), facilityId));
    }

    public int setAdmissionPolicy(TenantContext ctx, String facilityId, Integer max) {
        requireWriter(ctx, Set.of("admin"));
        if (max == null || max < 1 || max > 100) throw new InpatientException(Kind.INVALID, "maxActivePerPatient must be between 1 and 100");
        requireFacility(ctx, facilityId);
        return tx.execute(ctx, () -> {
            w3.setMaxActivePerPatient(ctx.tenantId(), facilityId, max, ctx.actorId(), now());
            audit.record(ctx, facilityId, "UPDATE_FACILITY", facilityId, "Set the active admissions per patient limit of facility " + facilityId + " to " + max);
            return max;
        });
    }

    // ---- census -------------------------------------------------------------------------------------------------------------
    public CensusStatus census(TenantContext ctx, String facilityId) {
        requireReader(ctx);
        requireFacility(ctx, facilityId);
        return tx.execute(ctx, () -> status(ctx, facilityId));
    }

    public CensusStatus signCensus(TenantContext ctx, String facilityId, String reference, String idempotencyKey) {
        requireWriter(ctx, CENSUS_ROLES);
        key(idempotencyKey);
        if (reference == null || reference.isBlank() || reference.length() > 300) throw new InpatientException(Kind.INVALID, "a sign-off reference (300 characters at most) is required");
        requireFacility(ctx, facilityId);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("census|" + facilityId + "|" + reference);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new InpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                requireFacility(ctx, facilityId);
                return status(ctx, facilityId);
            }
            CensusStatus now = status(ctx, facilityId);
            if (now.wards().isEmpty()) throw new InpatientException(Kind.INVALID, "the facility has no wards to sign");
            if (!now.problems().isEmpty()) throw new InpatientException(Kind.INVALID, "the census cannot be signed: " + String.join("; ", now.problems()));
            var rows = w3.wardRows(ctx.tenantId(), facilityId);
            String json = snapshot(rows);
            w3.insertCensus(ctx.tenantId(), new Census(UUID.randomUUID().toString(), facilityId, reference.trim(), json, IdempotencyKeys.sha256(json), ctx.actorId(), now()));
            audit.record(ctx, facilityId, "UPDATE_FACILITY", facilityId, "Signed the ward and bed census of facility " + facilityId);
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, facilityId);
            return status(ctx, facilityId);
        });
    }

    private CensusStatus status(TenantContext ctx, String facilityId) {
        var rows = w3.wardRows(ctx.tenantId(), facilityId);
        List<WardCount> wards = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (var r : rows) {
            int occupied = w3.activeAdmissionsInWard(ctx.tenantId(), r.id());
            wards.add(new WardCount(r.id(), r.name(), r.capacity(), r.bedLabels().size(), occupied));
            if (r.capacity() <= 0) problems.add("ward " + r.name() + " has no recorded capacity");
            else if (r.bedLabels().size() > r.capacity()) problems.add("ward " + r.name() + " has more beds than its capacity");
        }
        var signed = w3.latestCensus(ctx.tenantId(), facilityId);
        boolean current = signed.isPresent() && signed.get().snapshotHash().equals(IdempotencyKeys.sha256(snapshot(rows)));
        return new CensusStatus(facilityId, signed.isPresent(), current, signed.map(Census::reference).orElse(null), signed.map(Census::signedBy).orElse(null), signed.map(Census::signedAt).orElse(null), wards, problems);
    }

    private void requireCensus(TenantContext ctx, String facilityId) {
        var s = status(ctx, facilityId);
        if (!s.signed()) throw new InpatientException(Kind.NOT_CONFIGURED, "the ward and bed census of the facility is not signed yet (UNSET)");
        if (!s.current()) throw new InpatientException(Kind.NOT_CONFIGURED, "the wards or beds changed since the census was signed; sign it again");
    }

    private void requireCapacity(TenantContext ctx, String wardId) {
        Ward w = repo.findWard(ctx.tenantId(), wardId).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "ward not found"));
        if (w.capacity() <= 0) throw new InpatientException(Kind.NOT_CONFIGURED, "the ward has no recorded capacity (UNSET)");
        if (w3.activeAdmissionsInWard(ctx.tenantId(), wardId) >= w.capacity()) throw new InpatientException(Kind.VERSION_CONFLICT, "the ward is at its recorded capacity of " + w.capacity());
    }

    private static String snapshot(List<WardRow> rows) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < rows.size(); i++) {
            var r = rows.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"id\":\"").append(esc(r.id())).append("\",\"name\":\"").append(esc(r.name())).append("\",\"capacity\":").append(r.capacity()).append(",\"beds\":[");
            for (int j = 0; j < r.bedLabels().size(); j++) { if (j > 0) sb.append(','); sb.append('"').append(esc(r.bedLabels().get(j))).append('"'); }
            sb.append("]}");
        }
        return sb.append(']').toString();
    }

    private static String esc(String s) { return s.replace("\\", "\\\\").replace("\"", "\\\""); }

    // ---- reservations -------------------------------------------------------------------------------------------------------
    public Reservation reserve(TenantContext ctx, String bedId, String patientId, Instant expiresAt, String reason, String idempotencyKey) {
        requireWriter(ctx, BED_ROLES);
        key(idempotencyKey);
        if (expiresAt == null) throw new InpatientException(Kind.INVALID, "expiresAt is required: a reservation always expires");
        if (patientId == null || patientId.isBlank()) throw new InpatientException(Kind.INVALID, "patientId is required");
        if (reason != null && reason.length() > 500) throw new InpatientException(Kind.INVALID, "reason is too long");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("bed-reservation|" + bedId + "|" + patientId + "|" + expiresAt + "|" + reason);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new InpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadReservation(ctx, prior.get().resultId(), false);
            }
            Instant now = now();
            if (!expiresAt.isAfter(now)) throw new InpatientException(Kind.INVALID, "expiresAt must be in the future");
            PatientSummary pt = patients.find(ctx, patientId).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "patient not found"));
            Bed bed = repo.findBed(ctx.tenantId(), bedId, true).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "bed not found"));
            requireFacility(ctx, bed.facilityId());
            bed = expireIfLapsed(ctx, bed);
            if (bed.status() != BedStatus.AVAILABLE) throw new InpatientException(Kind.VERSION_CONFLICT, "bed " + bed.label() + " is " + bed.status().db() + ", not available");
            Reservation r = new Reservation(UUID.randomUUID().toString(), bed.facilityId(), bed.id(), pt.id(), blank(reason), ctx.actorId(), now, expiresAt, "active", null, null, 1);
            if (!repo.saveBed(ctx.tenantId(), bed, new Bed(bed.id(), bed.facilityId(), bed.wardId(), bed.label(), BedStatus.RESERVED, null, bed.version()))) throw new InpatientException(Kind.VERSION_CONFLICT, "bed changed concurrently");
            w3.insertReservation(ctx.tenantId(), r);
            audit.record(ctx, bed.facilityId(), "UPDATE_FACILITY", r.id(), "Reserved bed " + bed.id() + " until " + expiresAt + " (reservation " + r.id() + ")");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, r.id());
            return r;
        });
    }

    public Reservation cancelReservation(TenantContext ctx, String id, long ifMatch) {
        requireWriter(ctx, BED_ROLES);
        return tx.execute(ctx, () -> {
            Reservation r = loadReservation(ctx, id, true);
            if (!"active".equals(r.status())) throw new InpatientException(Kind.VERSION_CONFLICT, "the reservation is " + r.status());
            if (r.version() != ifMatch) throw new InpatientException(Kind.PRECONDITION_FAILED, "the reservation changed (version " + r.version() + ")");
            close(ctx, r, "cancelled");
            return loadReservation(ctx, id, false);
        });
    }

    /** Expires every lapsed reservation of the caller's facilities; each one is audited. Also done lazily whenever a bed is touched. */
    public int expireLapsed(TenantContext ctx) {
        requireWriter(ctx, Set.of("admin", "clinician", "triage_nurse", "ward_nurse"));
        return tx.execute(ctx, () -> {
            int n = 0;
            for (Reservation r : w3.lapsedReservations(ctx.tenantId(), now(), ctx.allowedFacilityIds())) {
                Reservation locked = w3.findReservation(ctx.tenantId(), r.id(), true).orElseThrow();
                if ("active".equals(locked.status())) { close(ctx, locked, "expired"); n++; }
            }
            return n;
        });
    }

    public List<Reservation> reservations(TenantContext ctx, boolean activeOnly) {
        requireReader(ctx);
        return tx.execute(ctx, () -> w3.reservations(ctx.tenantId(), activeOnly, ctx.allowedFacilityIds()));
    }

    private Reservation loadReservation(TenantContext ctx, String id, boolean forUpdate) {
        Reservation r = w3.findReservation(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "reservation not found"));
        requireFacility(ctx, r.facilityId());
        return r;
    }

    /** Closes the reservation and frees its bed when the bed is still reserved. */
    private void close(TenantContext ctx, Reservation r, String status) {
        if (!w3.closeReservation(ctx.tenantId(), r.id(), status, ctx.actorId(), now(), r.version())) throw new InpatientException(Kind.VERSION_CONFLICT, "reservation changed concurrently");
        repo.findBed(ctx.tenantId(), r.bedId(), true).ifPresent(b -> {
            if (b.status() == BedStatus.RESERVED) repo.saveBed(ctx.tenantId(), b, new Bed(b.id(), b.facilityId(), b.wardId(), b.label(), BedStatus.AVAILABLE, null, b.version()));
        });
        audit.record(ctx, r.facilityId(), "UPDATE_FACILITY", r.id(), "Reservation " + r.id() + " of bed " + r.bedId() + " " + status);
    }

    private Bed expireIfLapsed(TenantContext ctx, Bed bed) {
        if (bed.status() != BedStatus.RESERVED) return bed;
        var res = w3.activeReservationOfBed(ctx.tenantId(), bed.id(), true);
        if (res.isPresent() && !res.get().expiresAt().isAfter(now())) {
            close(ctx, res.get(), "expired");
            return repo.findBed(ctx.tenantId(), bed.id(), true).orElseThrow();
        }
        return bed;
    }

    /** A reserved bed can be taken only by the patient it is reserved for; the reservation is then consumed. */
    private Bed takeOverReservation(TenantContext ctx, Bed bed, String patientId) {
        Bed b = expireIfLapsed(ctx, bed);
        if (b.status() != BedStatus.RESERVED) return b;
        Reservation r = w3.activeReservationOfBed(ctx.tenantId(), b.id(), true).orElseThrow(() -> new InpatientException(Kind.INVALID, "the bed is reserved"));
        if (!r.patientId().equals(patientId)) throw new InpatientException(Kind.VERSION_CONFLICT, "the bed is reserved for another patient until " + r.expiresAt());
        close(ctx, r, "consumed");
        return repo.findBed(ctx.tenantId(), b.id(), true).orElseThrow();
    }

    // ---- transfer -----------------------------------------------------------------------------------------------------------
    /** Moves an admitted patient to another bed of the same facility: both beds change in one transaction and the admission stays the same (linked history). */
    public Admission transfer(TenantContext ctx, String admissionId, String toBedId, String reason, long ifMatch, String idempotencyKey) {
        requireWriter(ctx, BED_ROLES);
        key(idempotencyKey);
        if (toBedId == null || toBedId.isBlank()) throw new InpatientException(Kind.INVALID, "toBedId is required");
        if (reason == null || reason.isBlank() || reason.length() > 500) throw new InpatientException(Kind.INVALID, "a reason (500 characters at most) is required");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("bed-transfer|" + admissionId + "|" + toBedId + "|" + reason + "|" + ifMatch);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new InpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadAdmission(ctx, prior.get().resultId(), false);
            }
            Admission a = loadAdmission(ctx, admissionId, true);
            if (a.status() != AdmissionStatus.ADMITTED) throw new InpatientException(Kind.INVALID, "only an admitted patient can be transferred");
            if (a.version() != ifMatch) throw new InpatientException(Kind.PRECONDITION_FAILED, "the admission changed (version " + a.version() + ")");
            if (toBedId.equals(a.bedId())) throw new InpatientException(Kind.INVALID, "the patient is already in that bed");
            // lock both beds in a fixed order so two concurrent transfers cannot deadlock
            boolean fromFirst = a.bedId().compareTo(toBedId) < 0;
            Bed first = repo.findBed(ctx.tenantId(), fromFirst ? a.bedId() : toBedId, true).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "bed not found"));
            Bed second = repo.findBed(ctx.tenantId(), fromFirst ? toBedId : a.bedId(), true).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "bed not found"));
            Bed from = fromFirst ? first : second;
            Bed to = fromFirst ? second : first;
            requireFacility(ctx, to.facilityId());
            if (!java.util.Objects.equals(to.facilityId(), a.facilityId())) throw new InpatientException(Kind.INVALID, "a transfer stays inside the facility");
            requireCensus(ctx, a.facilityId());
            Bed toBed = takeOverReservation(ctx, to, a.patientId());
            if (!toBed.wardId().equals(a.wardId())) requireCapacity(ctx, toBed.wardId());
            Bed target = valid(() -> toBed.occupiedBy(a.id()));
            if (!repo.saveBed(ctx.tenantId(), toBed, target)) throw new InpatientException(Kind.VERSION_CONFLICT, "bed changed concurrently");
            Bed fromNow = repo.findBed(ctx.tenantId(), from.id(), true).orElseThrow();
            if (!repo.saveBed(ctx.tenantId(), fromNow, fromNow.released())) throw new InpatientException(Kind.VERSION_CONFLICT, "bed changed concurrently");
            if (!w3.moveAdmission(ctx.tenantId(), a.id(), toBed.wardId(), toBed.id(), a.version())) throw new InpatientException(Kind.VERSION_CONFLICT, "admission changed concurrently");
            Instant now = now();
            w3.insertTransfer(ctx.tenantId(), a.facilityId(), new Transfer(UUID.randomUUID().toString(), a.id(), a.wardId(), a.bedId(), toBed.wardId(), toBed.id(), reason.trim(), ctx.actorId(), now));
            events.publish(ctx, a.facilityId(), a.id(), "admission", "inpatient_acute.admission.transferred", "{\"admissionId\":\"" + a.id() + "\",\"patientId\":\"" + a.patientId() + "\",\"fromBedId\":\"" + a.bedId() + "\",\"toBedId\":\"" + toBed.id() + "\",\"toWardId\":\"" + toBed.wardId() + "\"}");
            audit.record(ctx, a.facilityId(), "UPDATE_PATIENT", a.id(), "Transferred admission " + a.id() + " from bed " + a.bedId() + " to bed " + toBed.id());
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, a.id());
            return loadAdmission(ctx, a.id(), false);
        });
    }

    public List<Transfer> transfers(TenantContext ctx, String admissionId) {
        requireReader(ctx);
        return tx.execute(ctx, () -> { loadAdmission(ctx, admissionId, false); return w3.transfers(ctx.tenantId(), admissionId); });
    }

    // ---- structured discharge -----------------------------------------------------------------------------------------------
    public Admission discharge(TenantContext ctx, String admissionId, DischargeInput in, long ifMatch, String idempotencyKey) {
        requireWriter(ctx, ADMIT_ROLES);
        key(idempotencyKey);
        String[] parts = {in.diagnosis(), in.course(), in.medicationReconciliation(), in.procedures(), in.condition(), in.followUp(), in.referrals(), in.alerts()};
        String[] names = {"diagnosis", "course", "medicationReconciliation", "procedures", "condition", "followUp", "referrals", "alerts"};
        for (int i = 0; i < parts.length; i++) {
            if (parts[i] == null || parts[i].isBlank()) throw new InpatientException(Kind.INVALID, names[i] + " is required (write 'none' explicitly when there is nothing to record)");
            if (parts[i].length() > 10000) throw new InpatientException(Kind.INVALID, names[i] + " is too long");
        }
        if (!Boolean.TRUE.equals(in.signed())) throw new InpatientException(Kind.INVALID, "signed must be true: the clinician signs the discharge summary");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("structured-discharge|" + admissionId + "|" + ifMatch + "|" + String.join("\u0001", parts));
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new InpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadAdmission(ctx, prior.get().resultId(), false);
            }
            Admission before = loadAdmission(ctx, admissionId, true);
            if (before.version() != ifMatch) throw new InpatientException(Kind.PRECONDITION_FAILED, "the admission changed (version " + before.version() + ")");
            Instant now = now();
            Admission after = valid(() -> before.discharged(in.diagnosis().trim() + "\n" + in.course().trim(), ctx.actorId(), now));
            if (!repo.saveAdmission(ctx.tenantId(), before, after)) throw new InpatientException(Kind.VERSION_CONFLICT, "version mismatch");
            repo.findBed(ctx.tenantId(), before.bedId(), true).ifPresent(b -> { if (admissionId.equals(b.currentAdmissionId())) repo.saveBed(ctx.tenantId(), b, b.released()); });
            w3.insertDischarge(ctx.tenantId(), after.facilityId(), new Discharge(admissionId, in.diagnosis().trim(), in.course().trim(), in.medicationReconciliation().trim(), in.procedures().trim(), in.condition().trim(),
                    in.followUp().trim(), in.referrals().trim(), in.alerts().trim(), ctx.actorId(), now));
            events.publish(ctx, after.facilityId(), admissionId, "admission", "inpatient_acute.admission.discharged", "{\"admissionId\":\"" + admissionId + "\",\"patientId\":\"" + after.patientId() + "\",\"admittedAt\":\"" + after.admittedAt() + "\",\"dischargedAt\":\"" + after.dischargedAt() + "\"}");
            audit.record(ctx, after.facilityId(), "UPDATE_PATIENT", admissionId, "Signed the discharge summary and discharged admission " + admissionId);
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, admissionId);
            return loadAdmission(ctx, admissionId, false);
        });
    }

    /**
     * The signed discharge-summary record of a discharge made through the free-text route (bed controls OFF): the admitting diagnosis and the
     * clinician's narrative are kept, the structured sections the route does not capture are marked explicitly. Same transaction as the discharge.
     */
    void recordFreeTextSummary(TenantContext ctx, Admission after, String summary) {
        String course = summary == null || summary.isBlank() ? "not recorded" : summary.trim();
        String nr = "not recorded (free-text discharge)";
        w3.insertDischarge(ctx.tenantId(), after.facilityId(), new Discharge(after.id(), after.provisionalDiagnosis().trim(), course.length() > 10000 ? course.substring(0, 10000) : course,
                nr, nr, nr, nr, nr, nr, ctx.actorId(), after.dischargedAt() == null ? now() : after.dischargedAt()));
    }

    public Discharge dischargeSummary(TenantContext ctx, String admissionId) {
        var a = access.gate(ctx, CLINICAL_READ_ROLES, () -> new InpatientException(InpatientException.Kind.FORBIDDEN, "role not permitted"));
        gates.require(ctx, W3Gate.INPATIENT_BED_CONTROLS);
        return tx.execute(ctx, () -> { Admission adm = loadAdmission(ctx, admissionId, false); access.check(ctx, a, adm.patientId(), adm.facilityId(), "discharge_summary", adm.id()); return w3.findDischarge(ctx.tenantId(), admissionId).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "no structured discharge summary")); });
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------------
    private Admission loadAdmission(TenantContext ctx, String id, boolean forUpdate) {
        Admission a = repo.findAdmission(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new InpatientException(Kind.NOT_FOUND, "admission not found"));
        requireFacility(ctx, a.facilityId());
        return a;
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try { return s.get(); } catch (InpatientValidationException e) { throw new InpatientException(Kind.INVALID, e.getMessage()); }
    }
    private static void key(String k) { if (k == null || k.isBlank()) throw new InpatientException(Kind.INVALID, "Idempotency-Key header is required"); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new InpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }
    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new InpatientException(Kind.FORBIDDEN, "role not permitted");
    }
}
