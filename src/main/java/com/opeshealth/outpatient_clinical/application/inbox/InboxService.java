package com.opeshealth.outpatient_clinical.application.inbox;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.*;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Module 6 Clinician Workspace & Task Inbox (D505). Create (manual: which events create tasks automatically is an owner decision, not
 * defined in the TypeScript) and sign, a port of TS {@code signClinicianInboxTaskRecord} with the signer taken from the verified token.
 * Roles (placeholders, D37): read/create admin|clinician, sign clinician. No chain audit (D503).
 */
public class InboxService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician");
    public static final Set<String> CREATE_ROLES = Set.of("admin", "clinician");
    public static final Set<String> SIGN_ROLES = Set.of("clinician");

    public record CreateInput(String patientId, TaskType taskType, Priority priority, String assignedClinician, String taskCode, String summaryEn, String summaryFr) {}

    private final TenantScopedTransactions tx;
    private final InboxRepository repo;
    private final PatientDirectory patients;
    private final OutpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public InboxService(TenantScopedTransactions tx, InboxRepository repo, PatientDirectory patients, OutpatientEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public void authorizeCreate(TenantContext ctx) { requireRole(ctx, CREATE_ROLES); }

    public InboxTask create(TenantContext ctx, CreateInput in, String idempotencyKey) {
        requireRole(ctx, CREATE_ROLES);
        if (in == null) throw invalid("body is required");
        if (in.taskType() == null) throw invalid("taskType is required");
        if (in.priority() == null) throw invalid("priority is required");
        String assignee = required(in.assignedClinician(), 120, "assignedClinician");
        String en = required(in.summaryEn(), 1000, "summaryEn");
        String fr = required(in.summaryFr(), 1000, "summaryFr");
        String code = in.taskCode() == null || in.taskCode().isBlank() ? null : required(in.taskCode(), 64, "taskCode");
        if (in.patientId() == null || in.patientId().isBlank()) throw invalid("patientId is required");
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("inbox|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.find(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource")); if (!ctx.canAccessFacility(replayed.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed"); return replayed; }   // D521: replay re-checks facility access
                }
            }
            PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
            if (!ctx.canAccessFacility(pt.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            Instant now = now();
            InboxTask t = new InboxTask(UUID.randomUUID().toString(), pt.facilityId(), code, in.taskType(), in.priority(), pt.id(), assignee, en, fr, Status.PENDING, null, null,
                    ctx.actorId(), now, now, 1);
            repo.insert(ctx.tenantId(), t);
            publish(ctx, t, "created");
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, t.id());
            return t;
        });
    }

    public InboxTask get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id));
    }

    public InboxRepository.Page list(TenantContext ctx, InboxRepository.Filter f, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), f, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    public List<InboxRepository.Count> counts(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.counts(ctx.tenantId(), ctx.allowedFacilityIds()));
    }

    /** TS signClinicianInboxTaskRecord: status -> signed, signedBy, signedAt. signedBy = the verified actor (TS hard-coded it in the component). */
    public InboxTask sign(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, SIGN_ROLES);
        return tx.execute(ctx, () -> {
            InboxTask cur = load(ctx, id);
            if (cur.status() == Status.SIGNED) throw new Failure(Kind.STATE_CONFLICT, "task already signed");
            if (cur.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
            InboxTask next = cur.sign(ctx.actorId(), now());
            if (!repo.update(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "task changed concurrently");
            publish(ctx, next, "signed");
            return next;
        });
    }

    private InboxTask load(TenantContext ctx, String id) {
        InboxTask t = repo.find(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "task not found"));
        if (!ctx.canAccessFacility(t.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return t;
    }

    /** Ids, type, priority and status only: no summary text leaves the module. */
    private void publish(TenantContext ctx, InboxTask t, String what) {
        events.publish(ctx, t.facilityId(), t.id(), "clinician_inbox_task", "outpatient_clinical.clinician_inbox_task." + what,
                "{\"taskId\":\"" + t.id() + "\",\"patientId\":\"" + t.patientId() + "\",\"taskType\":\"" + t.taskType().db() + "\",\"priority\":\"" + t.priority().db()
                        + "\",\"status\":\"" + t.status().db() + "\",\"version\":" + t.version() + "}");
    }

    private static String required(String v, int max, String what) {
        if (v == null || v.isBlank()) throw invalid(what + " is required");
        if (v.length() > max) throw invalid(what + " too long (max " + max + ")");
        return v;
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static Failure invalid(String m) { return new Failure(Kind.INVALID, m); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
