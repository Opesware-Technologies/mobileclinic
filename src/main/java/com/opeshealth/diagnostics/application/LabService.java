package com.opeshealth.diagnostics.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.diagnostics.application.DiagnosticsException.Kind;
import com.opeshealth.diagnostics.application.DiagnosticsRepository.Page;
import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.diagnostics.domain.LabOrder.DiagnosticsValidationException;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Laboratory orders (checklist 12; BR-012): order, specimen workflow, result entry, cancel. Authorisation: role + facility on every call, tenant by RLS.
 * Differences from the TypeScript engine (D34): accession numbers from an atomic per-facility counter (TypeScript used array length + 81); specimen notes
 * are structured notes (TypeScript appended them to the clinical indication); the verifier is the authenticated actor (TypeScript defaulted to a named demo
 * doctor); results cannot be overwritten and a completed order cannot be cancelled; critical results raise an event. Role sets are placeholders until Part 11:
 * order = clinician, specimen/results/cancel = clinician|admin (lab technician roles do not exist yet), read = admin|clinician|saas_admin.
 */
public class LabService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public LabService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    /** W3 (D1052): the gate and the clinic data of the release workflow; OFF and absent until wired (a hand-built service behaves exactly as before). */
    private com.opeshealth.platform.application.W3Gates gates = com.opeshealth.platform.application.W3Gates.ALL_OFF;
    private W3DiagnosticsRepository w3;

    /** Wires the W3 release workflow controls (D1050-D1056). Returns this service. */
    public LabService withControls(com.opeshealth.platform.application.W3Gates gates, W3DiagnosticsRepository w3) {
        this.gates = java.util.Objects.requireNonNull(gates, "gates"); this.w3 = w3;
        return this;
    }

    boolean workflowOn(TenantContext ctx) { return w3 != null && gates.isOn(ctx, com.opeshealth.platform.domain.W3Gate.LAB_RELEASE_WORKFLOW); }

    /** Under the release workflow lab staff and clinicians enter results; an administrator never does (D1052). */
    public static final Set<String> ENTRY_ROLES = Set.of("lab_technician", "clinician");

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> ORDER_ROLES = Set.of("clinician");
    public static final Set<String> WORK_ROLES = Set.of("clinician");   // feat/rbac-tightening: admin removed (cancelling a lab order is a clinical act)
    /** The lab desk (D760): reads lab orders, updates the specimen and enters results; never orders, cancels or touches radiology. */
    /** feat/rbac-tightening: lab results are clinical content; no admin (an admin reads one patient's results only through break-glass). */
    public static final Set<String> LAB_READ_ROLES = Set.of("clinician", "saas_admin", "lab_technician");
    public static final Set<String> LAB_BENCH_ROLES = Set.of("clinician", "lab_technician");   // feat/rbac-tightening: admin removed
    /** The imaging desk (D760): reads radiology studies and records the report; never orders or touches the lab. */
    public static final Set<String> IMAGING_READ_ROLES = Set.of("clinician", "saas_admin", "radiographer");   // feat/rbac-tightening: admin only via break-glass
    public static final Set<String> IMAGING_REPORT_ROLES = Set.of("clinician", "radiographer");   // feat/rbac-tightening: admin removed
    private com.opeshealth.platform.application.access.ClinicalAccessPolicy access = com.opeshealth.platform.application.access.ClinicalAccessPolicy.ROUTINE_ONLY;
    public LabService withClinicalAccess(com.opeshealth.platform.application.access.ClinicalAccessPolicy p) { this.access = java.util.Objects.requireNonNull(p, "access"); return this; }

    /** First accession sequence number: TypeScript numbered from 81 (array length 80 + 1). Configurable placeholder. */
    public static final long DEFAULT_ACCESSION_START = 81;

    public record OrderInput(String patientId, LabOrder.Category category, String testName, LabOrder.SpecimenType specimenType, LabOrder.SpecimenStatus specimenStatus, LabOrder.Urgency urgency,
                             String clinicalIndication, String requestedBy) {}

    private final TenantScopedTransactions tx;
    private final DiagnosticsRepository repo;
    private final PatientDirectory patients;
    private final DiagnosticsEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private final long accessionStart;

    public LabService(TenantScopedTransactions tx, DiagnosticsRepository repo, PatientDirectory patients, DiagnosticsEvents events, IdempotencyKeys idempotency, Clock clock, long accessionStart) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock; this.accessionStart = accessionStart;
    }

    public LabOrder order(TenantContext ctx, OrderInput in, String idempotencyKey) {
        requireRole(ctx, ORDER_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("lab-order|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new DiagnosticsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.findLab(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(); if (!ctx.canAccessFacility(replayed.facilityId())) throw new DiagnosticsException(Kind.FACILITY_FORBIDDEN, "facility not allowed"); return replayed; }   // D521: replay re-checks facility access
                }
            }
            PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new DiagnosticsException(Kind.NOT_FOUND, "patient not found"));
            Instant now = now();
            int year = now.atZone(ZoneOffset.UTC).getYear();
            String accession;
            if (workflowOn(ctx)) {                                                       // D1056: ACC-{SITE}-{YYYY}-{NNNNNN}, never invented: a facility without a site code cannot issue one
                String site = w3.siteCode(ctx.tenantId(), pt.facilityId()).orElseThrow(() -> new DiagnosticsException(Kind.NOT_CONFIGURED, "the facility has no site code yet (UNSET); an administrator sets it before lab orders are accepted"));
                long n = repo.nextSequence(ctx.tenantId(), pt.facilityId(), "accession_site", year, 1);
                accession = "ACC-" + site + "-" + year + "-" + String.format("%06d", n);
                if (w3.accessionTaken(ctx.tenantId(), accession)) throw new DiagnosticsException(Kind.VERSION_CONFLICT, "accession number collision; nothing was written");
            } else {
                long seq = repo.nextSequence(ctx.tenantId(), pt.facilityId(), "accession", year, accessionStart);
                accession = "ACC-" + year + "-" + String.format("%03d", seq);        // TypeScript: padStart(3, '0')
            }
            LabOrder o;
            try {
                o = new LabOrder(UUID.randomUUID().toString(), pt.facilityId(), accession, pt.id(), pt.fullName(), pt.clinicNumber(), in.category(), in.testName(), in.specimenType(),
                        in.specimenStatus() == null ? LabOrder.SpecimenStatus.PENDING_COLLECTION : in.specimenStatus(), in.urgency(), in.clinicalIndication(),
                        in.requestedBy() == null || in.requestedBy().isBlank() ? ctx.actorId() : in.requestedBy(), ctx.actorId(), now, null, null, null, LabOrder.Status.PENDING, List.of(), null,
                        null, null, null, false, null, List.of(), 1);
            } catch (DiagnosticsValidationException e) {
                throw new DiagnosticsException(Kind.INVALID, e.getMessage());
            }
            repo.insertLab(ctx.tenantId(), o);
            events.publish(ctx, o.facilityId(), o.id(), "lab_order", "diagnostics.lab_order.ordered", "{\"labOrderId\":\"" + o.id() + "\",\"accession\":\"" + accession + "\",\"patientId\":\"" + pt.id() + "\",\"testName\":\"" + com.opeshealth.platform.application.JsonText.esc(o.testName()) + "\",\"category\":\"" + o.category().db() + "\",\"urgency\":\"" + o.urgency().db() + "\"}");
            audit.record(ctx, o.facilityId(), "CREATE_LAB_ORDER", o.id(), "Ordered lab test " + o.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, o.id());
            return o;
        });
    }

    public LabOrder get(TenantContext ctx, String id) {
        var a = access.gate(ctx, LAB_READ_ROLES, () -> new DiagnosticsException(DiagnosticsException.Kind.FORBIDDEN, "role not permitted"));
        return tx.execute(ctx, () -> { LabOrder o = load(ctx, id, false); access.check(ctx, a, o.patientId(), o.facilityId(), "lab_order", o.id()); return o; });
    }

    /** The policy of this module for other diagnostics services (lab workflow reads). */
    public com.opeshealth.platform.application.access.ClinicalAccessPolicy clinicalAccess() { return access; }

    /** feat/rbac-tightening: one patient's list may be opened by break-glass (logged); a cross-patient list only by the routine readers. */
    void patientScoped(TenantContext ctx, Set<String> roles, String patientId, String kind) {
        if (patientId == null || patientId.isBlank()) { access.routineOnly(ctx, roles, () -> new DiagnosticsException(DiagnosticsException.Kind.FORBIDDEN, "role not permitted")); return; }
        var a = access.gate(ctx, roles, () -> new DiagnosticsException(DiagnosticsException.Kind.FORBIDDEN, "role not permitted"));
        if (a == com.opeshealth.platform.application.access.ClinicalAccessPolicy.Access.ROUTINE) return;
        var pt = patients.find(ctx, patientId).orElseThrow(() -> new DiagnosticsException(Kind.NOT_FOUND, "patient not found"));
        if (!ctx.canAccessFacility(pt.facilityId())) throw new DiagnosticsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        access.check(ctx, a, patientId, pt.facilityId(), kind, patientId);
    }

    public Page<LabOrder> list(TenantContext ctx, String patientId, LabOrder.Status status, LabOrder.Urgency urgency, String cursor, int limit) {
        patientScoped(ctx, LAB_READ_ROLES, patientId, "lab_order_list");
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.labs(ctx.tenantId(), patientId, status, urgency, ctx.allowedFacilityIds(), cursor, l));
    }

    public LabOrder updateSpecimen(TenantContext ctx, String id, LabOrder.SpecimenStatus status, String note) {
        requireRole(ctx, LAB_BENCH_ROLES);
        return tx.execute(ctx, () -> {
            LabOrder before = load(ctx, id, true);
            LabOrder after = transition(() -> before.withSpecimenStatus(status, now(), note, ctx.actorId()));
            save(ctx, before, after);
            events.publish(ctx, after.facilityId(), id, "lab_order", "diagnostics.lab_order.specimen_updated", "{\"labOrderId\":\"" + id + "\",\"specimenStatus\":\"" + after.specimenStatus().db() + "\"}");
            audit.record(ctx, after.facilityId(), "UPDATE_LAB_ORDER", id, "Specimen status updated for lab order " + id);
            return load(ctx, id, false);
        });
    }

    /**
     * Records the results; the authenticated actor is the verifier (workflow OFF, as before). With the lab release workflow ON this is result ENTRY (D1052): the order
     * stays in progress until a separate verifier releases it, and a result beyond a clinic-configured critical limit is flagged critical (D1054).
     * {@code performedBy} is the technician's display name as entered.
     */
    public LabOrder recordResults(TenantContext ctx, String id, List<LabOrder.Result> results, String interpretation, String performedBy) {
        requireRole(ctx, LAB_BENCH_ROLES);
        return tx.execute(ctx, () -> {
            boolean workflow = workflowOn(ctx);
            if (workflow) requireRole(ctx, ENTRY_ROLES);
            LabOrder before = load(ctx, id, true);
            String by = performedBy == null || performedBy.isBlank() ? ctx.actorId() : performedBy;
            LabOrder after = workflow
                    ? transition(() -> before.withEnteredResults(withClinicCriticalLimits(ctx, before, results), interpretation, by, ctx.actorId(), now()))
                    : transition(() -> before.withResults(results, interpretation, by, ctx.actorId(), ctx.actorId(), now()));
            save(ctx, before, after);
            events.publish(ctx, after.facilityId(), id, "lab_order", workflow ? "diagnostics.lab_result.entered" : "diagnostics.lab_result.recorded", "{\"labOrderId\":\"" + id + "\",\"accession\":\"" + after.accessionNumber() + "\",\"critical\":" + after.hasCritical() + ",\"patientId\":\"" + after.patientId() + "\",\"testName\":\"" + com.opeshealth.platform.application.JsonText.esc(after.testName()) + "\"}");
            audit.record(ctx, after.facilityId(), "UPDATE_LAB_ORDER", id, (workflow ? "Entered lab results for lab order " : "Recorded lab results for lab order ") + id);
            if (after.hasCritical()) {
                // an internal event is NOT an escalation (D1055): the direct call is recorded through POST .../critical-escalations
                events.publish(ctx, after.facilityId(), id, "lab_order", "diagnostics.lab_result.critical", "{\"labOrderId\":\"" + id + "\",\"accession\":\"" + after.accessionNumber() + "\",\"patientId\":\"" + after.patientId() + "\"}");
            }
            return load(ctx, id, false);
        });
    }

    /** Clinic-configured critical limits (D1054): a numeric value beyond an applicable limit is flagged CRITICAL; a flag the technician set is never lowered. Nothing is configured by default. */
    List<LabOrder.Result> withClinicCriticalLimits(TenantContext ctx, LabOrder order, List<LabOrder.Result> in) {
        if (in == null || in.isEmpty() || w3 == null) return in;
        // only age and sex are read, for the applicability of a clinic reference; the lab desk has no patient-register role of its own, so the lookup uses the same tenant and facilities with a read role. Nothing of it is returned.
        PatientSummary pt = patients.find(new TenantContext(ctx.tenantId(), ctx.allowedFacilityIds(), ctx.actorId(), Set.of("clinician"), ctx.mfaVerified()), order.patientId()).orElse(null);
        List<LabOrder.Result> out = new java.util.ArrayList<>();
        for (LabOrder.Result r : in) {
            LabOrder.Flag flag = r.flag();
            java.math.BigDecimal v = numeric(r.value());
            if (v != null && flag != LabOrder.Flag.CRITICAL) {
                for (var ref : w3.activeReferences(ctx.tenantId(), order.testName(), r.parameter())) {
                    if (!applies(ref, pt)) continue;
                    if (ref.criticalLow() != null && v.compareTo(ref.criticalLow()) < 0 || ref.criticalHigh() != null && v.compareTo(ref.criticalHigh()) > 0) { flag = LabOrder.Flag.CRITICAL; break; }
                }
            }
            out.add(flag == r.flag() ? r : new LabOrder.Result(r.parameter(), r.value(), r.unit(), r.referenceRange(), flag));
        }
        return out;
    }

    static boolean applies(W3DiagnosticsRepository.Reference ref, PatientSummary pt) {
        if (pt == null) return "any".equals(ref.sex()) && ref.ageMinYears() == null && ref.ageMaxYears() == null;     // applicability unknown: only an unrestricted reference applies
        if (!"any".equals(ref.sex()) && !ref.sex().equalsIgnoreCase(pt.gender())) return false;
        return (ref.ageMinYears() == null || pt.ageYears() >= ref.ageMinYears()) && (ref.ageMaxYears() == null || pt.ageYears() <= ref.ageMaxYears());
    }

    static java.math.BigDecimal numeric(String v) {
        if (v == null) return null;
        try { return new java.math.BigDecimal(v.trim().replace(',', '.')); } catch (NumberFormatException e) { return null; }
    }

    public LabOrder cancel(TenantContext ctx, String id, String reason) {
        requireRole(ctx, WORK_ROLES);
        return tx.execute(ctx, () -> {
            LabOrder before = load(ctx, id, true);
            LabOrder after = transition(() -> before.cancelled(reason));
            save(ctx, before, after);
            events.publish(ctx, after.facilityId(), id, "lab_order", "diagnostics.lab_order.cancelled", "{\"labOrderId\":\"" + id + "\"}");
            audit.record(ctx, after.facilityId(), "DELETE_LAB_ORDER", id, "Cancelled lab order " + id);
            return load(ctx, id, false);
        });
    }

    private void save(TenantContext ctx, LabOrder before, LabOrder after) {
        if (!repo.saveLab(ctx.tenantId(), before, after)) throw new DiagnosticsException(Kind.VERSION_CONFLICT, "version mismatch");
    }

    private static LabOrder transition(java.util.function.Supplier<LabOrder> s) {
        try {
            return s.get();
        } catch (DiagnosticsValidationException e) {
            throw new DiagnosticsException(Kind.INVALID, e.getMessage());
        }
    }

    private LabOrder load(TenantContext ctx, String id, boolean forUpdate) {
        LabOrder o = repo.findLab(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new DiagnosticsException(Kind.NOT_FOUND, "lab order not found"));
        if (!ctx.canAccessFacility(o.facilityId())) throw new DiagnosticsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return o;
    }

    private Instant now() { return Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new DiagnosticsException(Kind.FORBIDDEN, "role not permitted");
    }
}
