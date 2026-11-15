package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.application.OutpatientRepository.Page;
import com.opeshealth.outpatient_clinical.application.OutpatientRepository.QueueEntry;
import com.opeshealth.outpatient_clinical.domain.ClinicalDecisionSupport;
import com.opeshealth.outpatient_clinical.domain.ClinicalValidationException;
import com.opeshealth.outpatient_clinical.domain.Preconsult;
import com.opeshealth.outpatient_clinical.domain.TriageScoring;
import com.opeshealth.outpatient_clinical.domain.TriageVitals;
import com.opeshealth.outpatient_clinical.domain.VitalSigns;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Triage visits and the waiting queue (checklist 5/20). Acuity is computed HERE by the ported rule {@link TriageScoring} (BR-001) and is never taken
 * from the client; decision-support alerts (BR-002) are returned with the outcome. Authorisation: role + facility on every call; tenant by RLS.
 * CLINICAL-RISK: owner clinical sign-off pending (docs/CLINICAL_REVIEW_TODO.md). Role sets are configurable placeholders until the Part 11 RBAC work.
 */
public class TriageService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public TriageService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> CLINICAL_WRITE_ROLES = Set.of("clinician");

    public record TriageInput(String patientId, String reasonForVisit, List<String> symptoms, String symptomNotes, int durationValue, Preconsult.DurationUnit durationUnit,
                              boolean tookPriorMedication, String priorMedicationDetails, int painScore, VitalSigns vitals) {}

    public record TriageOutcome(Preconsult preconsult, TriageVitals vitals, TriageScoring.Result score, List<ClinicalDecisionSupport.Alert> alerts) {}

    private final TenantScopedTransactions tx;
    private final OutpatientRepository repo;
    private final PatientDirectory patients;
    private final OutpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public TriageService(TenantScopedTransactions tx, OutpatientRepository repo, PatientDirectory patients, OutpatientEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public TriageOutcome record(TenantContext ctx, TriageInput in, String idempotencyKey) { return record(ctx, in, idempotencyKey, CLINICAL_WRITE_ROLES); }

    /** Same as {@link #record(TenantContext, TriageInput, String)} for an explicit role set: the nursing triage route (D1072) lets a nurse record triage; the checks and the effects are identical. */
    public TriageOutcome record(TenantContext ctx, TriageInput in, String idempotencyKey, Set<String> roles) {
        requireRole(ctx, roles);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("triage|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new OutpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    var replayed = repo.findPreconsult(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                    if (!ctx.canAccessFacility(replayed.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // D521
                    return outcomeOf(ctx, replayed);
                }
            }
            PatientSummary pt = patient(ctx, in.patientId());
            // "vitals present" is non-null as in TypeScript (an empty object still goes through the scoring path)
            TriageScoring.Result score = TriageScoring.score(in.vitals() == null ? null : in.vitals().forRules(), in.painScore());
            Instant now = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            Preconsult p;
            try {
                p = new Preconsult(UUID.randomUUID().toString(), pt.facilityId(), pt.id(), pt.fullName(), pt.clinicNumber(), in.reasonForVisit(), in.symptoms(), blank(in.symptomNotes()),
                        in.durationValue(), in.durationUnit(), in.tookPriorMedication(), blank(in.priorMedicationDetails()), in.painScore(), score.acuity(), Preconsult.Status.WAITING,
                        ctx.actorId(), now, 1);
            } catch (ClinicalValidationException e) {
                throw new OutpatientException(Kind.INVALID, e.getMessage());
            }
            repo.insertPreconsult(ctx.tenantId(), p);
            TriageVitals tv = null;
            if (in.vitals() != null) {
                tv = new TriageVitals(UUID.randomUUID().toString(), p.id(), pt.id(), in.vitals(), score.acuity(), ctx.actorId(), now);
                repo.insertVitals(ctx.tenantId(), pt.facilityId(), tv);
            }
            events.publish(ctx, pt.facilityId(), p.id(), "preconsult", "outpatient_clinical.preconsult.recorded",
                    "{\"preconsultId\":\"" + p.id() + "\",\"patientId\":\"" + pt.id() + "\",\"acuity\":\"" + score.acuity().db() + "\"}");
            audit.record(ctx, pt.facilityId(), "CREATE_TRIAGE", p.id(), "Recorded pre-consult triage " + p.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, p.id());
            return new TriageOutcome(p, tv, score, alertsFor(in.vitals(), pt.ageYears()));
        });
    }

    /** The waiting queue, newest first, with each visit's latest vitals (TypeScript getPreconsultQueue / searchPreconsultQueue). */
    public Page<QueueEntry> queue(TenantContext ctx, String text, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.waitingQueue(ctx.tenantId(), text == null ? "" : text.trim(), ctx.allowedFacilityIds(), cursor, l));
    }

    /** Stateless decision support for vitals entered on screen (BR-002). */
    public List<ClinicalDecisionSupport.Alert> evaluateAlerts(TenantContext ctx, VitalSigns vitals, int age) {
        requireRole(ctx, READ_ROLES);
        return alertsFor(vitals, age);
    }

    private static List<ClinicalDecisionSupport.Alert> alertsFor(VitalSigns v, int age) {
        return v == null ? List.of() : ClinicalDecisionSupport.evaluate(v.forRules(), age);
    }

    private TriageOutcome outcomeOf(TenantContext ctx, Preconsult p) {
        var entry = repo.waitingQueue(ctx.tenantId(), p.id(), ctx.allowedFacilityIds(), null, 1).items().stream().findFirst();
        var vitals = entry.flatMap(QueueEntry::latestVitals).orElse(null);
        TriageScoring.Result score = TriageScoring.score(vitals == null ? null : vitals.vitals().forRules(), p.painScore());
        return new TriageOutcome(p, vitals, score, vitals == null ? List.of() : alertsFor(vitals.vitals(), 30));
    }

    private PatientSummary patient(TenantContext ctx, String patientId) {
        return patients.find(ctx, patientId).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "patient not found"));
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s; }
}
