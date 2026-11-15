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

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> ORDER_ROLES = Set.of("clinician");
    public static final Set<String> WORK_ROLES = Set.of("clinician", "admin");
    /** The lab desk (D760): reads lab orders, updates the specimen and enters results; never orders, cancels or touches radiology. */
    public static final Set<String> LAB_READ_ROLES = Set.of("admin", "clinician", "saas_admin", "lab_technician");
    public static final Set<String> LAB_BENCH_ROLES = Set.of("clinician", "admin", "lab_technician");
    /** The imaging desk (D760): reads radiology studies and records the report; never orders or touches the lab. */
    public static final Set<String> IMAGING_READ_ROLES = Set.of("admin", "clinician", "saas_admin", "radiographer");
    public static final Set<String> IMAGING_REPORT_ROLES = Set.of("clinician", "admin", "radiographer");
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
            long seq = repo.nextSequence(ctx.tenantId(), pt.facilityId(), "accession", year, accessionStart);
            String accession = "ACC-" + year + "-" + String.format("%03d", seq);        // TypeScript: padStart(3, '0')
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
        requireRole(ctx, LAB_READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id, false));
    }

    public Page<LabOrder> list(TenantContext ctx, String patientId, LabOrder.Status status, LabOrder.Urgency urgency, String cursor, int limit) {
        requireRole(ctx, LAB_READ_ROLES);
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

    /** Records the results; the authenticated actor is the verifier. {@code performedBy} is the technician's display name as entered. */
    public LabOrder recordResults(TenantContext ctx, String id, List<LabOrder.Result> results, String interpretation, String performedBy) {
        requireRole(ctx, LAB_BENCH_ROLES);
        return tx.execute(ctx, () -> {
            LabOrder before = load(ctx, id, true);
            LabOrder after = transition(() -> before.withResults(results, interpretation, performedBy == null || performedBy.isBlank() ? ctx.actorId() : performedBy, ctx.actorId(), ctx.actorId(), now()));
            save(ctx, before, after);
            events.publish(ctx, after.facilityId(), id, "lab_order", "diagnostics.lab_result.recorded", "{\"labOrderId\":\"" + id + "\",\"accession\":\"" + after.accessionNumber() + "\",\"critical\":" + after.hasCritical() + ",\"patientId\":\"" + after.patientId() + "\",\"testName\":\"" + com.opeshealth.platform.application.JsonText.esc(after.testName()) + "\"}");
            audit.record(ctx, after.facilityId(), "UPDATE_LAB_ORDER", id, "Recorded lab results for lab order " + id);
            if (after.hasCritical()) {
                events.publish(ctx, after.facilityId(), id, "lab_order", "diagnostics.lab_result.critical", "{\"labOrderId\":\"" + id + "\",\"accession\":\"" + after.accessionNumber() + "\",\"patientId\":\"" + after.patientId() + "\"}");
            }
            return load(ctx, id, false);
        });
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
