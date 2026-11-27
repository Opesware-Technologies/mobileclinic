package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.application.WorkflowRepository.Page;
import com.opeshealth.hospital_operations.domain.Workflow.*;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Worklist reads and the clinician/pharmacist actions on them (D370-D375). Roles are placeholders until the Part 11 RBAC work:
 * read queues = admin|clinician|saas_admin; act (check in, complete, dispense, administer, request admission) = admin|clinician. Facility scope applies to every read and write.
 * DESK roles (D760): each desk login role sees and acts on ITS OWN queue only (triage_nurse: triage queue, check-ins, completing triage items; pharmacist: pharmacy queue and dispensing;
 * cashier: cashier queue (read; the bill closes when it is paid); lab_technician: lab queue, completing lab items; radiographer: imaging queue, completing imaging items), nothing else:
 * no other queue, no administration, no admission request, no bed assignment. The role gate runs before any lookup or body validation.
 */
public class WorkflowService {
    private AuditRecorder audit = AuditRecorder.NONE;
    public WorkflowService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WORK_ROLES = Set.of("admin", "clinician");
    /** The queue each DESK login role may read (D760); a configurable placeholder, see docs/CLINICAL_REVIEW_TODO.md. */
    public static final Map<String, Set<Queue>> DESK_QUEUES = Map.of("triage_nurse", Set.of(Queue.TRIAGE), "pharmacist", Set.of(Queue.PHARMACY), "cashier", Set.of(Queue.CASHIER),
            "lab_technician", Set.of(Queue.LAB), "radiographer", Set.of(Queue.IMAGING), "pharmacy_assistant", Set.of(Queue.PHARMACY));   // feat/rbac-tightening: + pharmacy_assistant (pharmacy queue only)
    /** Desk roles that may mark an item of their own queue done by hand (not the cashier: the bill closes when it is paid). Pharmacy audit (section 2): the pharmacist may close a
     *  PHARMACY item by hand (a shortfall that will not be filled, a patient who left); admin and clinician still cannot close a pharmacy item without dispensing it. */
    public static final Set<String> DESK_COMPLETE_ROLES = Set.of("triage_nurse", "lab_technician", "radiographer", "pharmacist");
    private static final Set<String> ANY_READ = union(READ_ROLES, DESK_QUEUES.keySet());
    private static final Set<String> CHECK_IN_ROLES = union(WORK_ROLES, Set.of("triage_nurse"));
    private static final Set<String> COMPLETE_ROLES = union(WORK_ROLES, DESK_COMPLETE_ROLES);
    private static final Set<String> DISPENSE_ROLES = Set.of("pharmacist", "pharmacy_assistant");   // feat/rbac-tightening: + pharmacy_assistant (only through a pharmacist-verified order)   // W1 (D1018): only a pharmacist dispenses (narrowed from admin|clinician|pharmacist)

    private static Set<String> union(Set<String> a, Set<String> b) {
        var s = new java.util.HashSet<>(a);
        s.addAll(b);
        return Set.copyOf(s);
    }

    public record AdministrationInput(String patientId, AdminKind kind, String itemRef, String description, int quantity) {}
    public record Administered(String id, String patientId, String kind, String itemRef, int quantity, String invoiceId, boolean unpriced, boolean chargeDuplicate) {}
    public record DispenseOutcome(WorkItem item, int requested, int deducted, int missing, boolean unpriced, boolean replay) {}

    private final TenantScopedTransactions tx;
    private final WorkflowRepository repo;
    private final PatientDirectory patients;
    private final ChargePort charges;
    private final PharmacyPort pharmacy;
    private final WorkflowEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AdmissionPort admissions;

    /** Wires the bed check-in port (D765); without it the bed assignment is refused as unavailable. */
    public WorkflowService withAdmissions(AdmissionPort admissions) { this.admissions = java.util.Objects.requireNonNull(admissions, "admissions"); return this; }

    public WorkflowService(TenantScopedTransactions tx, WorkflowRepository repo, PatientDirectory patients, ChargePort charges, PharmacyPort pharmacy, WorkflowEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.charges = charges; this.pharmacy = pharmacy; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    // ---- reads ---------------------------------------------------------------------------------------------------------------
    /** Role gate first, so a refused role gets 403 whatever the path says (the controller parses the queue name after this). */
    public void requireReadRole(TenantContext ctx) { requireRole(ctx, ANY_READ); }
    public void requireWorkRole(TenantContext ctx) { requireRole(ctx, WORK_ROLES); }

    public Page<WorkItem> queue(TenantContext ctx, Queue queue, Status status, String patientId, String cursor, int limit) {
        requireRole(ctx, ANY_READ);
        requireQueueAccess(ctx, queue);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), queue, status == null ? Status.OPEN : status, patientId, ctx.allowedFacilityIds(), cursor, l));
    }

    public WorkItem get(TenantContext ctx, String id) {
        requireRole(ctx, ANY_READ);
        return tx.execute(ctx, () -> {
            WorkItem it = load(ctx, id, false);
            requireQueueAccess(ctx, it.queue());
            return it;
        });
    }

    // ---- actions -------------------------------------------------------------------------------------------------------------
    /** A returning patient joins the triage queue (first registration does it automatically). */
    public WorkItem checkIn(TenantContext ctx, String patientId, String key) {
        requireRole(ctx, CHECK_IN_ROLES);
        return tx.execute(ctx, () -> {
            PatientSummary pt = patient(ctx, patientId);
            return createOnce(ctx, pt, Queue.TRIAGE, "checkin:" + keyOrFail(key), "patient", pt.id(), "Triage: patient checked in", Priority.ROUTINE, null, Map.of());
        });
    }

    /** The doctor's admission order: the bed/admission team sees it in the ADMISSION queue until the patient is admitted. */
    public WorkItem requestAdmission(TenantContext ctx, String patientId, String provisionalDiagnosis, String wardCategory, String key) {
        requireRole(ctx, WORK_ROLES);
        if (provisionalDiagnosis == null || provisionalDiagnosis.isBlank()) throw new OperationsException(Kind.INVALID, "provisional diagnosis is required");
        return tx.execute(ctx, () -> {
            PatientSummary pt = patient(ctx, patientId);
            Map<String, String> d = new LinkedHashMap<>();
            d.put("provisionalDiagnosis", provisionalDiagnosis.trim());
            if (wardCategory != null && !wardCategory.isBlank()) d.put("wardCategory", wardCategory.trim());
            WorkItem it = createOnce(ctx, pt, Queue.ADMISSION, "admreq:" + keyOrFail(key), "admission_request", UUID.randomUUID().toString(), "Admission requested", Priority.ROUTINE, null, d);
            audit.record(ctx, pt.facilityId(), "CREATE_ENCOUNTER", it.id(), "Admission requested, worklist item " + it.id());
            return it;
        });
    }

    /** Marks an open item done by hand (triage seen, scan performed...). Pharmacy items are completed by {@link #dispense}. */
    public WorkItem complete(TenantContext ctx, String id) {
        requireRole(ctx, COMPLETE_ROLES);
        return tx.execute(ctx, () -> {
            WorkItem before = load(ctx, id, true);
            requireQueueAccess(ctx, before.queue());
            if (before.queue() == Queue.PHARMACY && !ctx.roles().contains("pharmacist")) throw new OperationsException(Kind.INVALID, "a pharmacy item is completed by dispensing it");
            if (before.status() == Status.DONE) return before;
            WorkItem after = valid(() -> before.completed(now(), ctx.actorId()));
            if (!repo.save(ctx.tenantId(), before, after)) throw new OperationsException(Kind.VERSION_CONFLICT, "item changed concurrently");
            events.publish(ctx, after.facilityId(), id, "worklist_item", "hospital_operations.worklist.completed", "{\"itemId\":\"" + id + "\",\"queue\":\"" + after.queue().db() + "\"}");
            return repo.find(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    /**
     * The pharmacist dispenses a prescription line: stock is deducted (movement record; never below zero, a shortfall is recorded), the dispensed quantity is charged on the open invoice at
     * the clinic tariff, and the item is done. IDEMPOTENT: dispensing a done item changes nothing; the stock movement and the charge each carry a unique key derived from the item id.
     * Nothing dispensed (no stock at all) leaves the item OPEN.
     */
    public DispenseOutcome dispense(TenantContext ctx, String id) {
        requireRole(ctx, DISPENSE_ROLES);
        return tx.execute(ctx, () -> {
            WorkItem before = load(ctx, id, true);
            requireQueueAccess(ctx, before.queue());
            if (before.queue() != Queue.PHARMACY) throw new OperationsException(Kind.INVALID, "only pharmacy items can be dispensed");
            if (before.status() == Status.DONE) return new DispenseOutcome(before, before.quantity() == null ? 0 : before.quantity(), 0, 0, false, true);
            if (before.status() != Status.OPEN) throw new OperationsException(Kind.INVALID, "the item is " + before.status().db());
            String med = before.detail().get("medicationId");
            if (med == null || before.quantity() == null) throw new OperationsException(Kind.INVALID, "the item has no medication to dispense");
            // C-14: when the pharmacist already supplied everything on the prescription order's confirm sheet (verification, scan, lot, price), the item is closed here
            // without a second deduction or charge.
            Integer left = pharmacy.remaining(ctx, before.detail().get("encounterId"), med);
            if (left != null && left == 0) {
                WorkItem after = valid(() -> before.completed(now(), ctx.actorId()));
                if (!repo.save(ctx.tenantId(), before, after)) throw new OperationsException(Kind.VERSION_CONFLICT, "item changed concurrently");
                events.publish(ctx, after.facilityId(), id, "worklist_item", "hospital_operations.worklist.completed", "{\"itemId\":\"" + id + "\",\"queue\":\"pharmacy\",\"via\":\"prescription_order\"}");
                return new DispenseOutcome(repo.find(ctx.tenantId(), id, false).orElseThrow(), before.quantity(), 0, 0, false, false);
            }
            PharmacyPort.Dispensed d = pharmacy.dispenseVerified(ctx, before.facilityId(), before.detail().get("encounterId"), med, before.quantity(), "rx:" + id, "dispense:" + id);
            boolean unpriced = false;
            if (d.deducted() > 0 || d.replay()) {
                int billable = d.replay() ? before.quantity() : d.deducted();
                var posted = charges.post(ctx, new ChargePort.Charge(before.patientId(), ChargePort.Kind.MEDICATION, d.name() == null ? List.of(med) : List.of(d.name(), med),
                        "Dispensed: " + (d.name() == null ? before.title() : d.name()), billable, "dispense:" + id));
                unpriced = posted.unpriced();
                WorkItem after = valid(() -> before.completed(now(), ctx.actorId()));
                if (!repo.save(ctx.tenantId(), before, after)) throw new OperationsException(Kind.VERSION_CONFLICT, "item changed concurrently");
                events.publish(ctx, after.facilityId(), id, "worklist_item", "hospital_operations.worklist.dispensed",
                        "{\"itemId\":\"" + id + "\",\"deducted\":" + d.deducted() + ",\"missing\":" + d.missing() + ",\"unpriced\":" + unpriced + "}");
                return new DispenseOutcome(repo.find(ctx.tenantId(), id, false).orElseThrow(), before.quantity(), d.deducted(), d.missing(), unpriced, d.replay());
            }
            return new DispenseOutcome(before, before.quantity(), 0, d.missing(), false, false);
        });
    }

    /** A treatment / procedure / service / medication given to the patient is recorded and charged automatically at the clinic tariff. Idempotent on the required Idempotency-Key. */
    public Administered administer(TenantContext ctx, AdministrationInput in, String key) {
        requireRole(ctx, WORK_ROLES);
        keyOrFail(key);
        if (in.kind() == null) throw new OperationsException(Kind.INVALID, "kind is required");
        if (in.itemRef() == null || in.itemRef().isBlank()) throw new OperationsException(Kind.INVALID, "item reference is required");
        if (in.quantity() <= 0) throw new OperationsException(Kind.INVALID, "quantity must be positive");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("administration|" + in);
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new OperationsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return new Administered(prior.get().resultId(), in.patientId(), in.kind().db(), in.itemRef(), in.quantity(), null, false, true);
            }
            PatientSummary pt = patient(ctx, in.patientId());
            String id = UUID.randomUUID().toString();
            String desc = in.description() == null || in.description().isBlank() ? in.itemRef().trim() : in.description().trim();
            repo.insertAdministration(ctx.tenantId(), id, pt.facilityId(), pt.id(), in.kind().db(), in.itemRef().trim(), desc, in.quantity(), ctx.actorId(), now());
            var posted = charges.post(ctx, new ChargePort.Charge(pt.id(), in.kind() == AdminKind.MEDICATION ? ChargePort.Kind.MEDICATION : ChargePort.Kind.SERVICE, List.of(in.itemRef().trim()),
                    (in.kind().db() + ": " + desc), in.quantity(), "administration:" + id));
            events.publish(ctx, pt.facilityId(), id, "administration", "hospital_operations.administration.recorded", "{\"administrationId\":\"" + id + "\",\"kind\":\"" + in.kind().db() + "\",\"unpriced\":" + posted.unpriced() + "}");
            idempotency.remember(ctx.tenantId(), key, hash, id);
            return new Administered(id, pt.id(), in.kind().db(), in.itemRef().trim(), in.quantity(), posted.invoiceId(), posted.unpriced(), false);
        });
    }

    public record BedAssignment(WorkItem item, String admissionId, String bedId, String wardId, boolean replay) {}

    /**
     * BED CHECK-IN (D765): the admission team takes an open ADMISSION-queue item (the doctor's admission order) and puts the patient in a bed. The admission itself is done by inpatient_acute
     * through {@link AdmissionPort} (bed occupied, admission recorded, event + audit there); this adds nothing but the hand-off: the admission request is marked done in the same step. admin|clinician only.
     * IDEMPOTENT on the Idempotency-Key (the inpatient module replays the same admission, never a second one).
     */
    public BedAssignment assignBed(TenantContext ctx, String itemId, String bedId, String wardId, String key) {
        requireRole(ctx, WORK_ROLES);
        keyOrFail(key);
        if (bedId == null || bedId.isBlank()) throw new OperationsException(Kind.INVALID, "bedId is required");
        if (admissions == null) throw new OperationsException(Kind.INVALID, "bed assignment is not available");
        return tx.execute(ctx, () -> {
            WorkItem before = load(ctx, itemId, true);
            if (before.queue() != Queue.ADMISSION) throw new OperationsException(Kind.INVALID, "only an admission request can be assigned a bed");
            String hash = IdempotencyKeys.sha256("bed-assignment|" + itemId + "|" + bedId.trim() + "|" + wardId);
            var prior = idempotency.find(ctx.tenantId(), key.trim());
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new OperationsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return new BedAssignment(before, prior.get().resultId(), bedId.trim(), wardId == null || wardId.isBlank() ? null : wardId.trim(), true);
            }
            if (before.status() != Status.OPEN) throw new OperationsException(Kind.INVALID, "the admission request is " + before.status().db());
            String diagnosis = before.detail().get("provisionalDiagnosis");
            if (diagnosis == null || diagnosis.isBlank()) throw new OperationsException(Kind.INVALID, "the admission request has no provisional diagnosis");
            var admitted = admissions.admit(ctx, before.patientId(), bedId.trim(), wardId == null || wardId.isBlank() ? null : wardId.trim(), diagnosis, "bed:" + itemId + ":" + key.trim());
            WorkItem after = valid(() -> before.completed(now(), ctx.actorId()));
            if (!repo.save(ctx.tenantId(), before, after)) throw new OperationsException(Kind.VERSION_CONFLICT, "item changed concurrently");
            events.publish(ctx, after.facilityId(), itemId, "worklist_item", "hospital_operations.worklist.completed", "{\"itemId\":\"" + itemId + "\",\"queue\":\"" + after.queue().db() + "\"}");
            audit.record(ctx, after.facilityId(), "CREATE_ENCOUNTER", itemId, "Bed assigned for admission request " + itemId + ", admission " + admitted.admissionId());
            idempotency.remember(ctx.tenantId(), key.trim(), hash, admitted.admissionId());
            return new BedAssignment(repo.find(ctx.tenantId(), itemId, false).orElseThrow(), admitted.admissionId(), admitted.bedId(), admitted.wardId(), false);
        });
    }

    // ---- helpers -------------------------------------------------------------------------------------------------------------
    private WorkItem createOnce(TenantContext ctx, PatientSummary pt, Queue q, String dedupe, String refType, String refId, String title, Priority p, Integer qty, Map<String, String> detail) {
        Instant now = now();
        WorkItem it = valid(() -> new WorkItem(UUID.randomUUID().toString(), pt.facilityId(), q, dedupe, pt.id(), pt.fullName(), refType, refId, title, p, qty, detail, Status.OPEN, now, now, null, null, 1));
        repo.insertIfAbsent(ctx.tenantId(), it);
        return repo.findByDedupe(ctx.tenantId(), dedupe, false).orElseThrow();
    }

    private PatientSummary patient(TenantContext ctx, String patientId) {
        PatientSummary pt = patients.find(ctx, patientId).orElseThrow(() -> new OperationsException(Kind.NOT_FOUND, "patient not found"));
        if (!ctx.canAccessFacility(pt.facilityId())) throw new OperationsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return pt;
    }

    private WorkItem load(TenantContext ctx, String id, boolean forUpdate) {
        WorkItem it = repo.find(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new OperationsException(Kind.NOT_FOUND, "worklist item not found"));
        if (!ctx.canAccessFacility(it.facilityId())) throw new OperationsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return it;
    }

    private static String keyOrFail(String key) {
        if (key == null || key.isBlank()) throw new OperationsException(Kind.INVALID, "Idempotency-Key header is required");
        return key.trim();
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try { return s.get(); } catch (WorkflowValidationException e) { throw new OperationsException(Kind.INVALID, e.getMessage()); }
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    /** A desk role reads and acts on ITS OWN queue only; admin, clinician and saas_admin (read) see every queue. */
    private static void requireQueueAccess(TenantContext ctx, Queue queue) {
        if (ctx.roles().stream().anyMatch(READ_ROLES::contains)) return;
        for (String r : ctx.roles()) {
            Set<Queue> own = DESK_QUEUES.get(r);
            if (own != null && own.contains(queue)) return;
        }
        throw new OperationsException(Kind.FORBIDDEN, "role not permitted for this queue");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OperationsException(Kind.FORBIDDEN, "role not permitted");
    }
}
