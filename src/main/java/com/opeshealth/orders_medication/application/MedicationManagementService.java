package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.OrderingRepository.Page;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.Ordering;
import com.opeshealth.orders_medication.domain.Ordering.ReconLine;
import com.opeshealth.orders_medication.domain.Ordering.Reconciliation;
import com.opeshealth.orders_medication.domain.Ordering.RefillRequest;
import com.opeshealth.orders_medication.domain.Ordering.Setting;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Module 9, E-prescribing and medication management (D1338-D1341): the medication reconciliation record (a clinician decides continue, stop or change for every listed medicine; the platform
 * suggests nothing) and the refill / renewal request worklist (a clinician approves or denies; approval creates NO prescription: a new order is written through the prescription-order lifecycle).
 * The expiry of an undecided request is a clinic setting, UNSET by default. Controlled-substance policy, PDMP and 2FA are NOT built (placeholders in docs/CLINICAL_REVIEW_TODO.md).
 */
public class MedicationManagementService extends OrderingSupport {
    public static final Set<String> CLINICIAN_ROLES = Set.of("clinician");
    public static final Set<String> REQUEST_ROLES = Set.of("admin", "clinician");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "pharmacist", "saas_admin");

    public record LineInput(String medicationName, String dose, String frequency, String source, String decision, String note) {}
    public record ReconInput(String facilityId, String patientId, String encounterId, String context, List<LineInput> lines) {}
    public record RefillInput(String facilityId, String patientId, String prescriptionOrderId, String medicationName, String kind, String note) {}
    /** {@code expired} is null while the clinic has not set an expiry (UNSET). */
    public record RefillResult(RefillRequest request, Boolean expired) {}
    public record RefillPage(List<RefillResult> items, String nextCursor) {}

    public MedicationManagementService(TenantScopedTransactions tx, OrderingRepository repo, StockEvents events, IdempotencyKeys idempotency, Clock clock) { super(tx, repo, events, idempotency, clock); }

    public MedicationManagementService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    // ---- reconciliation -------------------------------------------------------------------------------------------------------
    public Reconciliation createRecon(TenantContext ctx, ReconInput in, String key) {
        requireRole(ctx, CLINICIAN_ROLES);
        requireKey(key);
        return tx.execute(ctx, () -> idempotentCreate(ctx, key, "mrc|" + in, id -> repo.findRecon(ctx.tenantId(), id, false), Reconciliation::id, Reconciliation::facilityId, () -> {
            String facility = requireText(in.facilityId(), "facilityId", 64);
            requireFacility(ctx, facility);
            Instant now = now();
            Reconciliation r = new Reconciliation(UUID.randomUUID().toString(), facility, requireText(in.patientId(), "patientId", 120), in.encounterId() == null || in.encounterId().isBlank() ? null : in.encounterId().trim(),
                    oneOf(in.context(), Ordering.RECON_CONTEXTS, "context"), "draft", lines(in.lines()), null, null, ctx.actorId(), now, now, 1);
            repo.insertRecon(ctx.tenantId(), r);
            record(ctx, facility, "GENERATE_DOCUMENT", r.id(), "Medication reconciliation " + r.id() + " started", "med_reconciliation", "orders_medication.med_reconciliation.created");
            return r;
        }));
    }

    public Reconciliation updateRecon(TenantContext ctx, String id, long ifMatch, List<LineInput> in) {
        requireRole(ctx, CLINICIAN_ROLES);
        return tx.execute(ctx, () -> {
            Reconciliation b = loadRecon(ctx, id, ifMatch);
            if (!b.state().equals("draft")) throw new StockException(Kind.CONFLICT, "a completed reconciliation cannot be edited");
            Reconciliation n = withLines(b, lines(in), "draft", null, null, now());
            saved(repo.updateRecon(ctx.tenantId(), n, ifMatch), "reconciliation");
            record(ctx, b.facilityId(), "GENERATE_DOCUMENT", id, "Medication reconciliation " + id + " updated", "med_reconciliation", "orders_medication.med_reconciliation.updated");
            return repo.findRecon(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    /** Completes only when there is at least one line and every line has a clinician decision (no line left unreviewed). */
    public Reconciliation completeRecon(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, CLINICIAN_ROLES);
        return tx.execute(ctx, () -> {
            Reconciliation b = loadRecon(ctx, id, ifMatch);
            if (!b.state().equals("draft")) throw new StockException(Kind.CONFLICT, "the reconciliation is already completed");
            if (b.lines().isEmpty()) throw new StockException(Kind.CONFLICT, "a reconciliation needs at least one medication line");
            if (b.lines().stream().anyMatch(l -> l.decision().equals("unreviewed"))) throw new StockException(Kind.CONFLICT, "every line needs a decision (continue, stop or change) before completion");
            Instant now = now();
            saved(repo.updateRecon(ctx.tenantId(), withLines(b, b.lines(), "completed", ctx.actorId(), now, now), ifMatch), "reconciliation");
            record(ctx, b.facilityId(), "GENERATE_DOCUMENT", id, "Medication reconciliation " + id + " completed", "med_reconciliation", "orders_medication.med_reconciliation.completed");
            return repo.findRecon(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Reconciliation getRecon(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Reconciliation r = repo.findRecon(ctx.tenantId(), id, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "reconciliation not found"));
            requireFacility(ctx, r.facilityId());
            return r;
        });
    }

    public Page<Reconciliation> listRecon(TenantContext ctx, String patientId, String state, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        if (state != null) oneOf(state, Set.of("draft", "completed"), "state");
        return tx.execute(ctx, () -> repo.pageRecon(ctx.tenantId(), ctx.allowedFacilityIds(), patientId, state, cursor, CpoeService.clamp(limit)));
    }

    private Reconciliation loadRecon(TenantContext ctx, String id, long ifMatch) {
        Reconciliation r = repo.findRecon(ctx.tenantId(), id, true).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "reconciliation not found"));
        requireFacility(ctx, r.facilityId());
        checkVersion(r.version(), ifMatch, "reconciliation");
        return r;
    }

    private static Reconciliation withLines(Reconciliation b, List<ReconLine> lines, String state, String by, Instant at, Instant now) {
        return new Reconciliation(b.id(), b.facilityId(), b.patientId(), b.encounterId(), b.context(), state, lines, by, at, b.createdBy(), b.createdAt(), now, b.version());
    }

    private static List<ReconLine> lines(List<LineInput> in) {
        if (in == null) return List.of();
        if (in.size() > 100) throw new StockException(Kind.INVALID, "a reconciliation has at most 100 lines");
        List<ReconLine> out = new ArrayList<>();
        for (LineInput l : in) {
            if (l == null) throw new StockException(Kind.INVALID, "a line cannot be empty");
            out.add(new ReconLine(requireText(l.medicationName(), "medicationName", 200), optionalText(l.dose(), "dose", 200), optionalText(l.frequency(), "frequency", 200),
                    oneOf(l.source(), Ordering.RECON_SOURCES, "source"), oneOf(l.decision() == null ? "unreviewed" : l.decision(), Ordering.RECON_DECISIONS, "decision"), optionalText(l.note(), "note", 500)));
        }
        return out;
    }

    // ---- refill / renewal worklist ---------------------------------------------------------------------------------------------
    public RefillResult requestRefill(TenantContext ctx, RefillInput in, String key) {
        requireRole(ctx, REQUEST_ROLES);
        requireKey(key);
        RefillRequest r = tx.execute(ctx, () -> idempotentCreate(ctx, key, "rfr|" + in, id -> repo.findRefill(ctx.tenantId(), id, false), RefillRequest::id, RefillRequest::facilityId, () -> {
            String facility = requireText(in.facilityId(), "facilityId", 64);
            requireFacility(ctx, facility);
            Instant now = now();
            RefillRequest q = new RefillRequest(UUID.randomUUID().toString(), facility, requireText(in.patientId(), "patientId", 120), in.prescriptionOrderId() == null || in.prescriptionOrderId().isBlank() ? null : in.prescriptionOrderId().trim(),
                    requireText(in.medicationName(), "medicationName", 200), oneOf(in.kind(), Ordering.REFILL_KINDS, "kind"), optionalText(in.note(), "note", 500), "requested", ctx.actorId(), null, null, null, now, now, 1);
            repo.insertRefill(ctx.tenantId(), q);
            record(ctx, facility, "GENERATE_DOCUMENT", q.id(), "Refill request " + q.id() + " raised", "refill_request", "orders_medication.refill_request.requested");
            return q;
        }));
        return tx.execute(ctx, () -> withExpiry(r, expiryDays(ctx)));
    }

    /** Approval records the clinician's decision; it creates no prescription and moves no stock. */
    public RefillResult approve(TenantContext ctx, String id, long ifMatch) { return decide(ctx, id, ifMatch, "approved", null); }

    public RefillResult deny(TenantContext ctx, String id, long ifMatch, String reason) { return decide(ctx, id, ifMatch, "denied", reason); }

    private RefillResult decide(TenantContext ctx, String id, long ifMatch, String state, String reason) {
        requireRole(ctx, CLINICIAN_ROLES);
        return tx.execute(ctx, () -> {
            RefillRequest b = repo.findRefill(ctx.tenantId(), id, true).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "refill request not found"));
            requireFacility(ctx, b.facilityId());
            checkVersion(b.version(), ifMatch, "refill request");
            if (!b.state().equals("requested")) throw new StockException(Kind.CONFLICT, "only a requested refill can be decided (it is " + b.state() + ")");
            String why = state.equals("denied") ? requireText(reason, "reason", 500) : null;
            Instant now = now();
            RefillRequest n = new RefillRequest(b.id(), b.facilityId(), b.patientId(), b.prescriptionOrderId(), b.medicationName(), b.kind(), b.note(), state, b.requestedBy(), ctx.actorId(), now, why, b.createdAt(), now, b.version());
            saved(repo.updateRefill(ctx.tenantId(), n, ifMatch), "refill request");
            record(ctx, b.facilityId(), "GENERATE_DOCUMENT", id, "Refill request " + id + " " + state, "refill_request", "orders_medication.refill_request." + state);
            return withExpiry(repo.findRefill(ctx.tenantId(), id, false).orElseThrow(), expiryDays(ctx));
        });
    }

    public RefillResult getRefill(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            RefillRequest r = repo.findRefill(ctx.tenantId(), id, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "refill request not found"));
            requireFacility(ctx, r.facilityId());
            return withExpiry(r, expiryDays(ctx));
        });
    }

    public RefillPage listRefill(TenantContext ctx, String patientId, String state, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        if (state != null) oneOf(state, Set.of("requested", "approved", "denied"), "state");
        return tx.execute(ctx, () -> {
            Page<RefillRequest> p = repo.pageRefill(ctx.tenantId(), ctx.allowedFacilityIds(), patientId, state, cursor, CpoeService.clamp(limit));
            Integer days = expiryDays(ctx);
            return new RefillPage(p.items().stream().map(r -> withExpiry(r, days)).toList(), p.nextCursor());
        });
    }

    private Integer expiryDays(TenantContext ctx) { return repo.findSetting(ctx.tenantId(), "refill_request_expiry_days", false).map(Setting::valueInt).orElse(null); }

    private RefillResult withExpiry(RefillRequest r, Integer days) {
        Boolean expired = days == null ? null : (r.state().equals("requested") && Duration.between(r.createdAt(), now()).compareTo(Duration.ofDays(days)) > 0);
        return new RefillResult(r, expired);
    }
}
