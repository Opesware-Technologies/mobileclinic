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
import com.opeshealth.platform.application.ClinicalGates;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.RulePolicies;
import com.opeshealth.platform.domain.ClinicalGate;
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

    /** Per-tenant clinical gates (W1). Default ALL OFF: until a real gate source is wired nothing clinical runs. */
    private ClinicalGates gates = ClinicalGates.ALL_OFF;

    public TriageService withGates(ClinicalGates gates) {
        this.gates = java.util.Objects.requireNonNull(gates, "gates");
        return this;
    }

    /** Versioned rule policies (D1200). Default {@link RulePolicies#LEGACY}: the legacy-ported values, exactly as before, until a real source is wired. */
    private RulePolicies policies = RulePolicies.LEGACY;

    public TriageService withRulePolicies(RulePolicies policies) {
        this.policies = java.util.Objects.requireNonNull(policies, "policies");
        return this;
    }

    /** NEWS2 scorer for recorded vitals (C-10). Default {@link EarlyWarningScores#NONE}: nothing computed, reason stored. */
    private EarlyWarningScores earlyWarning = EarlyWarningScores.NONE;

    public TriageService withEarlyWarning(EarlyWarningScores earlyWarning) {
        this.earlyWarning = java.util.Objects.requireNonNull(earlyWarning, "earlyWarning");
        return this;
    }

    public static final String NEWS2_ESCALATION_EVENT = "outpatient_clinical.news2.escalation_required";

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> CLINICAL_WRITE_ROLES = Set.of("clinician");
    /** Nurse audit (X1): the waiting queue and a patient's vitals history are read by the triage nurse too; READ_ROLES (encounters, follow-ups, alerts) is unchanged.
     *  feat/rbac-tightening: no admin (the queue is a cross-patient list, never opened by break-glass; vitals history: an admin only via break-glass); + ward_nurse on the
     *  vitals history (same as triage_nurse outside the triage desk; the queue stays triage-only). */
    public static final Set<String> QUEUE_READ_ROLES = Set.of("clinician", "saas_admin", "triage_nurse");
    public static final Set<String> VITALS_READ_ROLES = Set.of("clinician", "saas_admin", "triage_nurse", "ward_nurse");
    /** feat/rbac-tightening: who reads clinical content ROUTINELY (READ_ROLES without admin; an admin goes through the ClinicalAccessPolicy break-glass). */
    public static final Set<String> CLINICAL_READ_ROLES = Set.of("clinician", "saas_admin");
    private com.opeshealth.platform.application.access.ClinicalAccessPolicy access = com.opeshealth.platform.application.access.ClinicalAccessPolicy.ROUTINE_ONLY;
    public TriageService withClinicalAccess(com.opeshealth.platform.application.access.ClinicalAccessPolicy p) { this.access = java.util.Objects.requireNonNull(p, "access"); return this; }

    public record TriageInput(String patientId, String reasonForVisit, List<String> symptoms, String symptomNotes, int durationValue, Preconsult.DurationUnit durationUnit,
                              boolean tookPriorMedication, String priorMedicationDetails, int painScore, VitalSigns vitals,
                              com.opeshealth.outpatient_clinical.domain.News2Observations observations) {
        public TriageInput(String patientId, String reasonForVisit, List<String> symptoms, String symptomNotes, int durationValue, Preconsult.DurationUnit durationUnit,
                           boolean tookPriorMedication, String priorMedicationDetails, int painScore, VitalSigns vitals) {
            this(patientId, reasonForVisit, symptoms, symptomNotes, durationValue, durationUnit, tookPriorMedication, priorMedicationDetails, painScore, vitals, null);
        }
    }

    /** {@code alertsEnabled=false}: the gate decision_support_alerts is OFF, so {@code alerts} is empty because the rule did not run (not because nothing was found). */
    public record TriageOutcome(Preconsult preconsult, TriageVitals vitals, TriageScoring.Result score, List<ClinicalDecisionSupport.Alert> alerts, boolean alertsEnabled,
                                int scorePolicyVersion, String scorePolicyLabel, int alertsPolicyVersion, String alertsPolicyLabel) {}

    /** The alerts together with the policy version that produced them (D1204). */
    public record AlertEvaluation(List<ClinicalDecisionSupport.Alert> alerts, int policyVersion, String policyLabel) {}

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
        gates.require(ctx, ClinicalGate.TRIAGE_SCORING);                       // BR-001: acuity is computed server-side only when the tenant signed the rule
        boolean alertsOn = gates.isOn(ctx, ClinicalGate.DECISION_SUPPORT_ALERTS);
        var cds = CdsRulePolicy.resolve(policies, ctx);
        var rules = TriageRulePolicy.resolve(policies, ctx);                  // D1200: the tenant's approved, effective policy version (default = legacy-ported)
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("triage|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new OutpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    var replayed = repo.findPreconsult(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                    if (!ctx.canAccessFacility(replayed.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // D521
                    return outcomeOf(ctx, replayed, alertsOn);
                }
            }
            PatientSummary pt = patient(ctx, in.patientId());
            // "vitals present" is non-null as in TypeScript (an empty object still goes through the scoring path)
            TriageScoring.Result score = TriageScoring.score(in.vitals() == null ? null : in.vitals().forRules(), in.painScore(), rules.params());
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
                var n2 = news2(ctx, pt, in);                                  // C-10: NEWS2 computed server-side on every vitals save, stored with the vitals
                tv = new TriageVitals(UUID.randomUUID().toString(), p.id(), pt.id(), in.vitals(), score.acuity(), ctx.actorId(), now, in.observations(), n2);
                repo.insertVitals(ctx.tenantId(), pt.facilityId(), tv);
                if (n2.notified())                                             // the clinic configured this trigger to alert the responsible clinician
                    events.publish(ctx, pt.facilityId(), tv.id(), "triage_vitals", NEWS2_ESCALATION_EVENT,
                            "{\"vitalsId\":\"" + tv.id() + "\",\"preconsultId\":\"" + p.id() + "\",\"patientId\":\"" + pt.id() + "\",\"triggerCode\":\"" + n2.triggerCode()
                                    + "\",\"score\":" + n2.score() + ",\"recordedBy\":\"" + ctx.actorId().replace("\"", "") + "\"}");
            }
            events.publish(ctx, pt.facilityId(), p.id(), "preconsult", "outpatient_clinical.preconsult.recorded",
                    "{\"preconsultId\":\"" + p.id() + "\",\"patientId\":\"" + pt.id() + "\",\"acuity\":\"" + score.acuity().db() + "\"}");
            audit.record(ctx, pt.facilityId(), "CREATE_TRIAGE", p.id(), "Recorded pre-consult triage " + p.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, p.id());
            return new TriageOutcome(p, tv, score, alertsOn ? alertsFor(in.vitals(), pt.ageYears(), cds.params()) : List.of(), alertsOn, rules.versionNo(), rules.label(), cds.versionNo(), cds.label());
        });
    }

    private com.opeshealth.outpatient_clinical.domain.News2Outcome news2(TenantContext ctx, PatientSummary pt, TriageInput in) {
        var o = in.observations();
        if (o == null || o.consciousness() == null || o.onSupplementalO2() == null || o.spo2Scale() == null)
            return com.opeshealth.outpatient_clinical.domain.News2Outcome.notComputed("not_requested", "consciousness (ACVPU), supplemental oxygen and the SpO2 scale were not all recorded");
        var r = earlyWarning.score(ctx, new EarlyWarningScores.Request(pt.ageYears(), in.vitals(), o));
        if (!"computed".equals(r.status())) return com.opeshealth.outpatient_clinical.domain.News2Outcome.notComputed(r.status(), r.reason());
        return new com.opeshealth.outpatient_clinical.domain.News2Outcome(r.status(), null, r.score(), r.riskLevel(), r.triggerCode(), r.redParameters(), r.responder(), r.responseTime(),
                r.responseConfigured() && r.notifyResponsibleClinician(), r.policyVersion(), r.policyLabel());
    }

    /** The waiting queue, newest first, with each visit's latest vitals (TypeScript getPreconsultQueue / searchPreconsultQueue). */
    public Page<QueueEntry> queue(TenantContext ctx, String text, String cursor, int limit) {
        access.routineOnly(ctx, QUEUE_READ_ROLES, () -> new OutpatientException(OutpatientException.Kind.FORBIDDEN, "role not permitted"));   // a cross-patient list of triage notes: never opened by break-glass
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.waitingQueue(ctx.tenantId(), text == null ? "" : text.trim(), ctx.allowedFacilityIds(), cursor, l));
    }

    /** Vitals history of one patient (D1570-D1573): triage and encounter vitals as recorded, newest first, cursor-paged. Role first, then patient + facility; read-only. */
    public Page<com.opeshealth.outpatient_clinical.domain.VitalsHistoryPoint> vitalsHistory(TenantContext ctx, String patientId, String cursor, int limit) {
        var a = access.gate(ctx, VITALS_READ_ROLES, () -> new OutpatientException(OutpatientException.Kind.FORBIDDEN, "role not permitted"));
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> {
            PatientSummary pt = patient(ctx, patientId);
            if (!ctx.canAccessFacility(pt.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            access.check(ctx, a, pt.id(), pt.facilityId(), "vitals_history", pt.id());
            return repo.vitalsHistory(ctx.tenantId(), patientId, ctx.allowedFacilityIds(), cursor, l);
        });
    }

    /** Stateless decision support for vitals entered on screen (BR-002). Refused (FEATURE_NOT_ENABLED) while the gate is OFF; the age must be given, it is never assumed. */
    public List<ClinicalDecisionSupport.Alert> evaluateAlerts(TenantContext ctx, VitalSigns vitals, Integer age) { return evaluateAlertsWithPolicy(ctx, vitals, age).alerts(); }

    public AlertEvaluation evaluateAlertsWithPolicy(TenantContext ctx, VitalSigns vitals, Integer age) {
        requireRole(ctx, READ_ROLES);
        gates.require(ctx, ClinicalGate.DECISION_SUPPORT_ALERTS);
        if (age == null || age < 0 || age > 150) throw new OutpatientException(Kind.INVALID, "age in years is required (0-150); it is never assumed");
        var cds = CdsRulePolicy.resolve(policies, ctx);
        return new AlertEvaluation(alertsFor(vitals, age, cds.params()), cds.versionNo(), cds.label());
    }

    private static List<ClinicalDecisionSupport.Alert> alertsFor(VitalSigns v, int age, ClinicalDecisionSupport.Params p) {
        return v == null ? List.of() : ClinicalDecisionSupport.evaluate(v.forRules(), age, p);
    }

    private TriageOutcome outcomeOf(TenantContext ctx, Preconsult p, boolean alertsOn) {
        var entry = repo.waitingQueue(ctx.tenantId(), p.id(), ctx.allowedFacilityIds(), null, 1).items().stream().findFirst();
        var vitals = entry.flatMap(QueueEntry::latestVitals).orElse(null);
        var rules = TriageRulePolicy.resolve(policies, ctx, p.createdAt());                                   // a replay is scored with the policy that was in force when the visit was recorded
        TriageScoring.Result score = TriageScoring.score(vitals == null ? null : vitals.vitals().forRules(), p.painScore(), rules.params());
        int age = patient(ctx, p.patientId()).ageYears();
        var cds = CdsRulePolicy.resolve(policies, ctx, p.createdAt());
        return new TriageOutcome(p, vitals, score, vitals == null || !alertsOn ? List.of() : alertsFor(vitals.vitals(), age, cds.params()), alertsOn, rules.versionNo(), rules.label(), cds.versionNo(), cds.label());
    }

    private PatientSummary patient(TenantContext ctx, String patientId) {
        return patients.find(ctx, patientId).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "patient not found"));
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s; }
}
