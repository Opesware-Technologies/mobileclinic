package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.application.W3OutpatientRepository.*;
import com.opeshealth.outpatient_clinical.domain.Encounter;
import com.opeshealth.outpatient_clinical.domain.Encounter.ClinicianRole;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.W3Gates;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.domain.W3Gate;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Consultation record controls (W3 Q-C14, D1069-D1074) behind the per-tenant gate {@code consultation_record_controls} (default OFF; with the gate OFF the services behave as before).
 * <ul>
 * <li>A recorded consultation note is signed (D1069) and immutable (insert-only grants); a correction is an addendum: a new timestamped, attributable row with a mandatory reason and a link to the
 * original (D1070). "Authorised treating clinician" is approximated by: a clinician login with access to the note's facility.</li>
 * <li>Consultations, diagnoses and prescriptions are doctors' work; a nurse login does triage and nursing follow-ups through their own routes; an administrator cannot alter clinical content (D1071, D1072).</li>
 * <li>Every view, addition and correction of an encounter is written to the insert-only access log in the same transaction (D1073).</li>
 * </ul>
 */
public class ConsultationControlsService {
    public static final Set<String> ADDENDUM_ROLES = Set.of("clinician");
    public static final Set<String> NURSING_ROLES = Set.of("clinician", "triage_nurse");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> LOG_ROLES = Set.of("admin");
    /** feat/rbac-tightening: routine readers of addenda and signatures (READ_ROLES without admin; an admin goes through the break-glass policy). */
    public static final Set<String> CLINICAL_READ_ROLES = Set.of("clinician", "saas_admin");
    private com.opeshealth.platform.application.access.ClinicalAccessPolicy access = com.opeshealth.platform.application.access.ClinicalAccessPolicy.ROUTINE_ONLY;
    public ConsultationControlsService withClinicalAccess(com.opeshealth.platform.application.access.ClinicalAccessPolicy p) { this.access = java.util.Objects.requireNonNull(p, "access"); return this; }

    private final TenantScopedTransactions tx;
    private final OutpatientRepository repo;
    private final W3OutpatientRepository w3;
    private final IdempotencyKeys idempotency;
    private final W3Gates gates;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public ConsultationControlsService(TenantScopedTransactions tx, OutpatientRepository repo, W3OutpatientRepository w3, IdempotencyKeys idempotency, W3Gates gates, Clock clock) {
        this.tx = tx; this.repo = repo; this.w3 = w3; this.idempotency = idempotency; this.gates = gates; this.clock = clock;
    }

    public ConsultationControlsService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a, "audit"); return this; }

    public boolean on(TenantContext ctx) { return gates.isOn(ctx, W3Gate.CONSULTATION_RECORD_CONTROLS); }

    /** Role first, then the tenant gate; controllers call this before they read a body. */
    public void requireWriter(TenantContext ctx, Set<String> roles) {
        requireRole(ctx, roles);
        gates.require(ctx, W3Gate.CONSULTATION_RECORD_CONTROLS);
    }

    /** Nurse audit: nursing triage (POST /nursing/preconsults) checks the role only, NOT the consultation_record_controls gate. The route has exactly the checks and effects of
     *  POST /preconsults (TriageService.record: clinical gate triage_scoring, patient, facility, idempotency) and writes no W3 record (signature, addendum, access log), so a hospital
     *  with the default gates OFF can still triage at the nursing desk. The gate keeps guarding addenda, signatures, the access log and the nursing follow-up route. */
    public void requireNursingTriage(TenantContext ctx) { requireRole(ctx, NURSING_ROLES); }

    // ---- hooks used by the existing services while the gate is ON ------------------------------------------------------------
    /** A consultation (diagnosis, prescription) is recorded by a doctor; a nurse login or a nurse-role record is refused. */
    void requireConsultationAuthor(TenantContext ctx, ClinicianRole role) {
        if (role != ClinicianRole.DOCTOR || ctx.hasRole("nurse") && !ctx.hasRole("doctor"))
            throw new OutpatientException(Kind.FORBIDDEN, "consultations, diagnoses and prescriptions are recorded by a doctor; a nurse records triage and nursing follow-ups");
    }

    /** The signature and the access-log entry of a newly recorded note; same transaction as the note. */
    void afterRecorded(TenantContext ctx, Encounter e) {
        w3.insertSignature(ctx.tenantId(), e.facilityId(), new Signature(e.id(), ctx.actorId(), roleOf(ctx), now()));
        log(ctx, e.facilityId(), e.patientId(), "encounter", e.id(), "add");
    }

    /** The author's attestation of a newly recorded note (same transaction); written whether or not the W3 controls are on. Idempotent. */
    void sign(TenantContext ctx, Encounter e) {
        w3.insertSignature(ctx.tenantId(), e.facilityId(), new Signature(e.id(), ctx.actorId(), roleOf(ctx), now()));
    }

    void logView(TenantContext ctx, String facilityId, String patientId, String recordType, String recordId) { log(ctx, facilityId, patientId, recordType, recordId, "view"); }

    // ---- addenda ------------------------------------------------------------------------------------------------------------
    public Addendum addAddendum(TenantContext ctx, String encounterId, String kind, String reason, String body, String correctsField, String idempotencyKey) {
        requireWriter(ctx, ADDENDUM_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new OutpatientException(Kind.INVALID, "Idempotency-Key header is required");
        String k = kind == null ? "addendum" : kind;
        if (!k.equals("addendum") && !k.equals("correction")) throw new OutpatientException(Kind.INVALID, "kind must be addendum or correction");
        if (reason == null || reason.isBlank() || reason.length() > 1000) throw new OutpatientException(Kind.INVALID, "a reason (1000 characters at most) is required");
        if (body == null || body.isBlank() || body.length() > 20000) throw new OutpatientException(Kind.INVALID, "the addendum text is required (20000 characters at most)");
        if (correctsField != null && (!k.equals("correction") || correctsField.length() > 80)) throw new OutpatientException(Kind.INVALID, "correctsField is only for a correction (80 characters at most)");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("encounter-addendum|" + encounterId + "|" + k + "|" + reason + "|" + body + "|" + correctsField);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new OutpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                loadEncounter(ctx, encounterId);                                                           // replay re-checks facility access (D521)
                return w3.addenda(ctx.tenantId(), encounterId).stream().filter(a -> a.id().equals(prior.get().resultId())).findFirst().orElseThrow();
            }
            Encounter e = loadEncounter(ctx, encounterId);
            Addendum a = new Addendum(UUID.randomUUID().toString(), encounterId, e.facilityId(), e.patientId(), w3.nextAddendumSeq(ctx.tenantId(), encounterId), k, reason.trim(), body.trim(), blank(correctsField), ctx.actorId(), roleOf(ctx), now());
            w3.insertAddendum(ctx.tenantId(), a);
            log(ctx, e.facilityId(), e.patientId(), "encounter_addendum", a.id(), k.equals("correction") ? "correct" : "add");
            audit.record(ctx, e.facilityId(), "CREATE_ENCOUNTER", a.id(), "Added " + k + " " + a.seq() + " to encounter " + encounterId);
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, a.id());
            return a;
        });
    }

    /** The addenda of a note, oldest first; reading them is a view of clinical information and is logged. */
    public List<Addendum> addenda(TenantContext ctx, String encounterId) {
        var a = access.gate(ctx, CLINICAL_READ_ROLES, () -> new OutpatientException(OutpatientException.Kind.FORBIDDEN, "role not permitted"));
        gates.require(ctx, W3Gate.CONSULTATION_RECORD_CONTROLS);
        return tx.execute(ctx, () -> {
            Encounter e = loadEncounter(ctx, encounterId);
            access.check(ctx, a, e.patientId(), e.facilityId(), "encounter_addendum", e.id());
            log(ctx, e.facilityId(), e.patientId(), "encounter_addendum", encounterId, "view");
            return w3.addenda(ctx.tenantId(), encounterId);
        });
    }

    public Signature signature(TenantContext ctx, String encounterId) {
        var a = access.gate(ctx, CLINICAL_READ_ROLES, () -> new OutpatientException(OutpatientException.Kind.FORBIDDEN, "role not permitted"));
        gates.require(ctx, W3Gate.CONSULTATION_RECORD_CONTROLS);
        return tx.execute(ctx, () -> {
            Encounter e = loadEncounter(ctx, encounterId);
            access.check(ctx, a, e.patientId(), e.facilityId(), "encounter_signature", e.id());
            log(ctx, e.facilityId(), e.patientId(), "encounter", encounterId, "view");
            return w3.signature(ctx.tenantId(), encounterId).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "the note was recorded before the controls were switched on and has no signature record"));
        });
    }

    /** Who accessed which record, newest first. Admin only (the privacy reader); reading the log is not itself logged. */
    public AccessPage accessLog(TenantContext ctx, String patientId, String cursor, int limit) {
        requireWriter(ctx, LOG_ROLES);
        return tx.execute(ctx, () -> w3.accessLog(ctx.tenantId(), patientId, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    private Encounter loadEncounter(TenantContext ctx, String id) {
        Encounter e = repo.findEncounter(ctx.tenantId(), id).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "encounter not found"));
        if (!ctx.canAccessFacility(e.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return e;
    }

    private void log(TenantContext ctx, String facilityId, String patientId, String recordType, String recordId, String action) {
        w3.log(ctx.tenantId(), new Access(UUID.randomUUID().toString(), now(), ctx.actorId(), roleOf(ctx), facilityId, patientId, recordType, recordId, action));
    }

    private static String roleOf(TenantContext ctx) { return String.join(",", new java.util.TreeSet<>(ctx.roles())); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted");
    }
}
