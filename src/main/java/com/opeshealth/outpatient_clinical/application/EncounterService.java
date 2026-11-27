package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.application.OutpatientRepository.Page;
import com.opeshealth.outpatient_clinical.domain.ClinicalValidationException;
import com.opeshealth.outpatient_clinical.domain.Encounter;
import com.opeshealth.outpatient_clinical.domain.Encounter.ClinicianRole;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.outpatient_clinical.domain.VitalSigns;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Records a clinical encounter (checklist 5; BR-006). In ONE transaction: the encounter with its prescriptions and lab tests, the follow-up when
 * one is requested, and closing the patient's waiting visits. Stock deduction is NOT done here: the module publishes
 * {@code outpatient_clinical.encounter.recorded} (with the prescribed items) through the outbox and orders_medication consumes it (module boundary).
 *
 * <p>Deliberate differences from TypeScript (D31): waiting visits are marked completed instead of deleted (history kept); a requested follow-up without
 * a date is rejected instead of silently dropped; the clinician is the authenticated actor and the role must match a doctor/nurse token role when present.
 */
public class EncounterService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public EncounterService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    /** W3 consultation record controls (D1069-D1074); null (or the gate OFF) = exactly the behaviour before. */
    private ConsultationControlsService controls;

    /** Wires the W3 consultation record controls. Returns this service. */
    public EncounterService withControls(ConsultationControlsService controls) { this.controls = controls; return this; }

    private boolean controlsOn(TenantContext ctx) { return controls != null && controls.on(ctx); }

    public record EncounterInput(String patientId, String preconsultId, String clinicianName, ClinicianRole clinicianRole, String chiefComplaint, String examinationNotes,
                                 String primaryDiagnosis, String secondaryDiagnosis, VitalSigns vitals, List<Encounter.LabTest> labTests, List<Encounter.PrescribedItem> prescriptions,
                                 boolean followUpRequired, LocalDate followUpDate, String followUpReason, String encounterNotes) {}

    public record Recorded(Encounter encounter, FollowUp followUp, int closedVisits) {}

    private final TenantScopedTransactions tx;
    private final OutpatientRepository repo;
    private final PatientDirectory patients;
    private final OutpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public EncounterService(TenantScopedTransactions tx, OutpatientRepository repo, PatientDirectory patients, OutpatientEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public Recorded record(TenantContext ctx, EncounterInput in, String idempotencyKey) {
        requireRole(ctx, TriageService.CLINICAL_WRITE_ROLES);
        boolean w3 = controlsOn(ctx);
        if (w3) controls.requireConsultationAuthor(ctx, in.clinicianRole());                  // D1071: consultations are a doctor's work
        if (in.clinicianRole() != null) {
            if (ctx.hasRole("doctor") && in.clinicianRole() != ClinicianRole.DOCTOR || ctx.hasRole("nurse") && in.clinicianRole() != ClinicianRole.NURSE) {
                throw new OutpatientException(Kind.INVALID, "clinicianRole does not match the authenticated role");
            }
        }
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("encounter|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new OutpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    Encounter e = repo.findEncounter(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                    if (!ctx.canAccessFacility(e.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // D521
                    return new Recorded(e, null, 0);
                }
            }
            PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "patient not found"));
            if (in.preconsultId() != null) {
                var pre = repo.findPreconsult(ctx.tenantId(), in.preconsultId()).orElseThrow(() -> new OutpatientException(Kind.INVALID, "unknown preconsultId"));
                if (!pre.patientId().equals(pt.id())) throw new OutpatientException(Kind.INVALID, "the triage visit belongs to another patient");
            }
            Instant now = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            Encounter e;
            try {
                e = new Encounter(UUID.randomUUID().toString(), pt.facilityId(), pt.id(), pt.fullName(), pt.clinicNumber(), in.preconsultId(), ctx.actorId(), in.clinicianName(), in.clinicianRole(),
                        LocalDate.now(clock), in.chiefComplaint(), in.examinationNotes(), in.primaryDiagnosis(), blank(in.secondaryDiagnosis()), in.vitals(), in.labTests(), in.prescriptions(),
                        in.followUpRequired(), in.followUpDate(), blank(in.followUpReason()), blank(in.encounterNotes()), now);
            } catch (ClinicalValidationException ex) {
                throw new OutpatientException(Kind.INVALID, ex.getMessage());
            }
            repo.insertEncounter(ctx.tenantId(), e);
            if (w3) controls.afterRecorded(ctx, e);                                                  // D1069, D1073: the note is signed and the addition is logged
            else if (controls != null) controls.sign(ctx, e);                                        // the author's signature is part of every consultation note, gate or not
            int closed = repo.closeWaitingPreconsults(ctx.tenantId(), pt.id(), e.id());
            FollowUp fu = null;
            if (e.followUpRequired()) {
                fu = new FollowUp(UUID.randomUUID().toString(), pt.facilityId(), pt.id(), pt.fullName(), pt.phone(), e.id(), FollowUp.Origin.ENCOUNTER, e.followUpDate(),
                        e.followUpReason() == null ? "Routine clinical follow-up" : e.followUpReason(), e.clinicianName(), FollowUp.Status.PENDING, null,
                        List.of(new FollowUp.Note("Scheduled during encounter", ctx.actorId(), now)), 1);
                repo.insertFollowUp(ctx.tenantId(), fu, ctx.actorId());
                events.publish(ctx, pt.facilityId(), fu.id(), "follow_up", "outpatient_clinical.follow_up.created", "{\"followUpId\":\"" + fu.id() + "\",\"encounterId\":\"" + e.id() + "\"}");
            }
            StringBuilder items = new StringBuilder();
            for (Encounter.PrescribedItem rx : e.prescriptions()) {
                if (items.length() > 0) items.append(',');
                items.append("{\"medicationId\":\"").append(rx.medicationId()).append("\",\"quantity\":").append(rx.quantityDispensed())
                        .append(",\"medicationName\":\"").append(com.opeshealth.platform.application.JsonText.esc(rx.medicationName())).append("\",\"dosage\":\"").append(com.opeshealth.platform.application.JsonText.esc(rx.dosage()))
                        .append("\",\"frequency\":\"").append(com.opeshealth.platform.application.JsonText.esc(rx.frequency())).append("\",\"durationDays\":").append(rx.durationDays()).append('}');
            }
            events.publish(ctx, pt.facilityId(), e.id(), "encounter", "outpatient_clinical.encounter.recorded",
                    "{\"encounterId\":\"" + e.id() + "\",\"patientId\":\"" + pt.id() + "\",\"prescriptions\":[" + items + "]}");
            audit.record(ctx, pt.facilityId(), "CREATE_ENCOUNTER", e.id(), "Saved clinical encounter " + e.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, e.id());
            return new Recorded(e, fu, closed);
        });
    }

    /** The consultation as other modules may see it (W1: a prescription order is linked to it). No clinical content, only the three ids. */
    public record ConsultationRef(String id, String facilityId, String patientId) {}

    public ConsultationRef consultationRef(TenantContext ctx, String id) {
        Encounter e = get(ctx, id);
        return new ConsultationRef(e.id(), e.facilityId(), e.patientId());
    }

    private com.opeshealth.platform.application.access.ClinicalAccessPolicy access = com.opeshealth.platform.application.access.ClinicalAccessPolicy.ROUTINE_ONLY;
    public EncounterService withClinicalAccess(com.opeshealth.platform.application.access.ClinicalAccessPolicy p) { this.access = java.util.Objects.requireNonNull(p, "access"); return this; }

    /** feat/rbac-tightening: routine clinical readers (TriageService.CLINICAL_READ_ROLES); an admin only with an active break-glass session for the encounter's patient. */
    public Encounter get(TenantContext ctx, String id) {
        var a = access.gate(ctx, TriageService.CLINICAL_READ_ROLES, () -> new OutpatientException(OutpatientException.Kind.FORBIDDEN, "role not permitted"));
        return tx.execute(ctx, () -> {
            Encounter e = repo.findEncounter(ctx.tenantId(), id).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "encounter not found"));
            if (!ctx.canAccessFacility(e.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            access.check(ctx, a, e.patientId(), e.facilityId(), "encounter", e.id());
            if (controlsOn(ctx)) controls.logView(ctx, e.facilityId(), e.patientId(), "encounter", e.id());   // D1073
            return e;
        });
    }

    /**
     * D592: FHIR R4 transaction bundle, the port of the TypeScript {@code generateFhirBundle}. Read-only: no write, no event; the TypeScript wrote no audit entry,
     * so none is written. Exactly one of {@code encounterId} / {@code patientId} must be given (the TypeScript demo fallback to the first record is not ported).
     * The encounter (or patient) must be in a facility the caller may access.
     */
    public java.util.Map<String, Object> fhirBundle(TenantContext ctx, String encounterId, String patientId) {
        var a = access.gate(ctx, TriageService.CLINICAL_READ_ROLES, () -> new OutpatientException(OutpatientException.Kind.FORBIDDEN, "role not permitted"));
        boolean byEnc = encounterId != null && !encounterId.isBlank(), byPat = patientId != null && !patientId.isBlank();
        if (byEnc == byPat) throw new OutpatientException(Kind.INVALID, "exactly one of encounterId or patientId is required");
        return tx.execute(ctx, () -> {
            Encounter e = null;
            String pid = patientId;
            if (byEnc) {
                e = repo.findEncounter(ctx.tenantId(), encounterId).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "encounter not found"));
                if (!ctx.canAccessFacility(e.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                pid = e.patientId();
            }
            var d = patients.demographics(ctx, pid).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "patient not found"));
            access.check(ctx, a, pid, e == null ? null : e.facilityId(), "fhir_bundle", e == null ? pid : e.id());
            if (controlsOn(ctx)) controls.logView(ctx, e == null ? null : e.facilityId(), pid, "fhir_bundle", encounterId);   // D1073
            return com.opeshealth.outpatient_clinical.domain.FhirBundle.build(new com.opeshealth.outpatient_clinical.domain.FhirBundle.Demographics(d.id(), d.clinicNumber(),
                    d.nationalHealthId(), d.fullName(), d.ageYears(), d.gender(), d.phone(), d.village(), d.region(), d.healthDistrict()), e, java.time.Instant.now(clock));
        });
    }

    public Page<Encounter> listForPatient(TenantContext ctx, String patientId, String cursor, int limit) {
        var a = access.gate(ctx, TriageService.CLINICAL_READ_ROLES, () -> new OutpatientException(OutpatientException.Kind.FORBIDDEN, "role not permitted"));
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> {
            var pt = patients.find(ctx, patientId).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "patient not found"));
            access.check(ctx, a, pt.id(), pt.facilityId(), "encounter_list", pt.id());
            if (controlsOn(ctx)) controls.logView(ctx, pt.facilityId(), pt.id(), "encounter_list", null);   // D1073
            return repo.encountersOfPatient(ctx.tenantId(), patientId, ctx.allowedFacilityIds(), cursor, l);
        });
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s; }
}
