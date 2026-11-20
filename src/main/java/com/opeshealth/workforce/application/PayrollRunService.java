package com.opeshealth.workforce.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.application.WorkforceRepository.Page;
import com.opeshealth.workforce.domain.PayrollRuns.*;
import com.opeshealth.workforce.domain.Staff.*;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * Payroll runs and draft adjustments (V60420). HR (admin or hr_payroll) creates a run for a period and facility, adjusts draft payslips and submits the run; admin or accountant who
 * neither prepared nor submitted it approves, rejects (back to draft with a reason) or releases payment for the WHOLE run in one transaction (every payslip moves with it; the
 * database re-checks this at commit). Every transition is audited, published to the outbox, idempotent (Idempotency-Key) and optimistic (If-Match on the run version).
 */
public class PayrollRunService {
    public record RunInput(String periodMonth, String facilityId) {}
    public record AdjustmentInput(AdjustmentKind kind, AdjustmentType type, Long amountXaf, String reason, String relatedPayslipId) {}
    /** A run with the totals to show: frozen at submission, live (recomputed) while draft. */
    public record RunWithTotals(Run run, Totals totals) {}

    private final TenantScopedTransactions tx;
    private final WorkforceRepository repo;
    private final WorkforceEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private final PayrollParameters parameters;
    private AuditRecorder audit = AuditRecorder.NONE;

    public PayrollRunService(TenantScopedTransactions tx, WorkforceRepository repo, WorkforceEvents events, IdempotencyKeys idempotency, Clock clock, PayrollParameters parameters) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock; this.parameters = java.util.Objects.requireNonNull(parameters);
    }

    public PayrollRunService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    /** Role gates for the controller: checked BEFORE any header or body is parsed (403 first). */
    public void authorizePrepare(TenantContext ctx) { requireRole(ctx, StaffService.ROLES); }
    public void authorizeCheck(TenantContext ctx) { requireRole(ctx, StaffService.APPROVE_PAY_ROLES); }

    // ---- runs ---------------------------------------------------------------------------------------------------------------
    public RunWithTotals create(TenantContext ctx, RunInput in, String key) {
        requireRole(ctx, StaffService.ROLES);
        if (in == null || in.periodMonth() == null || !in.periodMonth().matches("^[0-9]{4}-(0[1-9]|1[0-2])$")) throw new WorkforceException(Kind.INVALID, "periodMonth must be yyyy-MM");
        String facility = in.facilityId() == null || in.facilityId().isBlank() ? null : in.facilityId().trim();
        requireFacility(ctx, facility);
        String material = "payroll-run|" + in.periodMonth() + "|" + facility;
        return tx.execute(ctx, () -> {
            String prior = replay(ctx, key, material);
            if (prior != null) return withTotals(ctx, loadRun(ctx, prior, false));
            if (repo.runExists(ctx.tenantId(), facility, in.periodMonth())) throw new WorkforceException(Kind.STATE_CONFLICT, "a payroll run already exists for this period and facility");
            long seq = repo.nextSequence(ctx.tenantId(), "payroll_run", in.periodMonth(), 1);
            Run r = valid(() -> Run.draft(UUID.randomUUID().toString(), "RUN-" + in.periodMonth() + "-" + String.format("%02d", seq), facility, in.periodMonth(), ctx.actorId(), now()));
            repo.insertRun(ctx.tenantId(), r);
            int joined = repo.attachDraftPayslips(ctx.tenantId(), r.id(), r.periodMonth(), facility);
            events.publish(ctx, facility, r.id(), "payroll_run", "workforce.payroll_run.created", "{\"runId\":\"" + r.id() + "\",\"period\":\"" + r.periodMonth() + "\",\"payslips\":" + joined + "}");
            audit.record(ctx, facility, "CREATE_PAYROLL_RUN", r.id(), "Created payroll run " + r.runNumber() + " for " + r.periodMonth() + " with " + joined + " draft payslip(s)");
            remember(ctx, key, material, r.id());
            return withTotals(ctx, repo.findRun(ctx.tenantId(), r.id(), false).orElseThrow());
        });
    }

    public RunWithTotals get(TenantContext ctx, String id) {
        requireRole(ctx, StaffService.PAYSLIP_READ_ROLES);
        return tx.execute(ctx, () -> withTotals(ctx, loadRun(ctx, id, false)));
    }

    public Page<RunWithTotals> list(TenantContext ctx, String periodMonth, PayslipStatus status, String cursor, int limit) {
        requireRole(ctx, StaffService.PAYSLIP_READ_ROLES);
        return tx.execute(ctx, () -> {
            var p = repo.runs(ctx.tenantId(), periodMonth, status, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200)));
            return new Page<>(p.items().stream().map(r -> withTotals(ctx, r)).toList(), p.nextCursor());
        });
    }

    public List<Payslip> payslips(TenantContext ctx, String runId) {
        requireRole(ctx, StaffService.PAYSLIP_READ_ROLES);
        return tx.execute(ctx, () -> { loadRun(ctx, runId, false); return repo.runPayslips(ctx.tenantId(), runId, false); });
    }

    /** draft -> submitted: the preparer (HR) hands the whole run to finance; the totals are frozen and every payslip moves to submitted. */
    public RunWithTotals submit(TenantContext ctx, String id, long expectedVersion, String key) {
        requireRole(ctx, StaffService.ROLES);
        return transition(ctx, id, expectedVersion, key, "submit", "submitted", "SUBMIT_PAYROLL_RUN",
                (r, totals) -> r.submitted(ctx.actorId(), now(), totals), p -> p.submitted(ctx.actorId(), now()), "Submitted payroll run %s for approval");
    }

    /** submitted -> approved: locks every payslip of the run. Never by the preparer/submitter, nor by anyone who generated or adjusted one of its payslips. */
    public RunWithTotals approve(TenantContext ctx, String id, long expectedVersion, String key) {
        requireRole(ctx, StaffService.APPROVE_PAY_ROLES);
        return transition(ctx, id, expectedVersion, key, "approve", "approved", "APPROVE_PAYROLL_RUN",
                (r, totals) -> r.approved(ctx.actorId(), now()), p -> p.approved(ctx.actorId(), now()), "Approved payroll run %s (maker-checker)");
    }

    /** submitted -> draft with a reason: every payslip goes back to draft and may be adjusted again. */
    public RunWithTotals reject(TenantContext ctx, String id, long expectedVersion, String reason, String key) {
        requireRole(ctx, StaffService.APPROVE_PAY_ROLES);
        return transition(ctx, id, expectedVersion, key, "reject|" + reason, "rejected", "REJECT_PAYROLL_RUN",
                (r, totals) -> r.rejected(ctx.actorId(), reason, now()), p -> p.rejected(ctx.actorId(), reason, now()), "Rejected payroll run %s back to draft");
    }

    /** approved -> paid: payment release for the whole run. */
    public RunWithTotals markPaid(TenantContext ctx, String id, long expectedVersion, String key) {
        requireRole(ctx, StaffService.APPROVE_PAY_ROLES);
        return transition(ctx, id, expectedVersion, key, "pay", "paid", "PAY_PAYROLL_RUN",
                (r, totals) -> r.paid(ctx.actorId(), now()), p -> p.paid(ctx.actorId(), now()), "Released payment of payroll run %s");
    }

    private RunWithTotals transition(TenantContext ctx, String id, long expectedVersion, String key, String step, String event, String auditAction, BiFunction<Run, Totals, Run> runStep,
                                     java.util.function.Function<Payslip, Payslip> slipStep, String detail) {
        String material = "payroll-run-" + step + "|" + id + "|" + expectedVersion;
        return tx.execute(ctx, () -> {
            if (replay(ctx, key, material) != null) return withTotals(ctx, loadRun(ctx, id, false));
            Run before = loadRun(ctx, id, true);
            if (before.version() != expectedVersion) throw new WorkforceException(Kind.VERSION_CONFLICT, "payroll run version is " + before.version() + ", not " + expectedVersion);
            List<Payslip> slips = repo.runPayslips(ctx.tenantId(), id, true);
            Totals live = repo.runTotals(ctx.tenantId(), id);
            if (!"submitted".equals(event) && before.frozenTotals() != null && !before.frozenTotals().equals(live))
                throw new WorkforceException(Kind.STATE_CONFLICT, "the run's payslips no longer match the totals frozen at submission");
            if ("approved".equals(event) || "paid".equals(event)) requireNotAdjuster(ctx, slips);
            Run after = valid(() -> runStep.apply(before, live));
            if (!repo.saveRun(ctx.tenantId(), before, after)) throw new WorkforceException(Kind.VERSION_CONFLICT, "payroll run changed concurrently");
            for (Payslip p : slips) {                                                                         // the database checks at commit that every payslip has the run status
                Payslip moved = valid(() -> slipStep.apply(p));
                if (!repo.savePayslip(ctx.tenantId(), p, moved)) throw new WorkforceException(Kind.VERSION_CONFLICT, "payslip " + p.payslipNumber() + " changed concurrently");
                events.publish(ctx, before.facilityId(), p.id(), "payslip", "workforce.payslip." + event, "{\"payslipId\":\"" + p.id() + "\",\"runId\":\"" + id + "\"}");
            }
            events.publish(ctx, before.facilityId(), id, "payroll_run", "workforce.payroll_run." + event,
                    "{\"runId\":\"" + id + "\",\"payslips\":" + slips.size() + ",\"netXaf\":" + live.netXaf() + ",\"actor\":\"" + ctx.actorId().replace("\"", "") + "\"}");
            audit.record(ctx, before.facilityId(), auditAction, id, String.format(detail, before.runNumber()) + ": " + slips.size() + " payslip(s), net " + live.netXaf() + " XAF (preparer " + before.preparedByActor() + ")");
            remember(ctx, key, material, id);
            return withTotals(ctx, repo.findRun(ctx.tenantId(), id, false).orElseThrow());
        });
    }

    /** The checker must not be someone who changed the money: an author of an active adjustment on any payslip of the run cannot approve or pay it. */
    private void requireNotAdjuster(TenantContext ctx, List<Payslip> slips) {
        for (Payslip p : slips)
            for (Adjustment a : repo.adjustments(ctx.tenantId(), p.id()))
                if (a.active() && a.createdByActor().equals(ctx.actorId())) throw new WorkforceException(Kind.SEPARATION_OF_DUTIES, "you adjusted payslip " + p.payslipNumber() + " of this run and cannot approve or pay it");
    }

    // ---- adjustments ----------------------------------------------------------------------------------------------------------
    public List<Adjustment> adjustments(TenantContext ctx, String payslipId) {
        requireRole(ctx, StaffService.PAYSLIP_READ_ROLES);
        return tx.execute(ctx, () -> { loadPayslip(ctx, payslipId, false); return repo.adjustments(ctx.tenantId(), payslipId); });
    }

    /** Adds an adjustment line to a DRAFT payslip and recomputes it (If-Match is the payslip version). */
    public Adjustment addAdjustment(TenantContext ctx, String payslipId, long expectedVersion, AdjustmentInput in, String key) {
        requireRole(ctx, StaffService.ROLES);
        if (in == null || in.amountXaf() == null) throw new WorkforceException(Kind.INVALID, "kind, type, amountXaf and reason are required");
        String material = "payroll-adjustment|" + payslipId + "|" + expectedVersion + "|" + in;
        return tx.execute(ctx, () -> {
            String prior = replay(ctx, key, material);
            if (prior != null) return repo.findAdjustment(ctx.tenantId(), prior).orElseThrow();
            Payslip before = draftForAdjustment(ctx, payslipId, expectedVersion);
            if (in.relatedPayslipId() != null && !in.relatedPayslipId().isBlank()) {
                Payslip related = loadPayslip(ctx, in.relatedPayslipId(), false);
                if (!related.employeeId().equals(before.employeeId())) throw new WorkforceException(Kind.INVALID, "the related payslip belongs to another employee");
                if (in.type() == AdjustmentType.REVERSAL && related.status() != PayslipStatus.PAID) throw new WorkforceException(Kind.INVALID, "a reversal corrects a PAID payslip; reject an unpaid one instead");
            }
            Adjustment a = valid(() -> new Adjustment(UUID.randomUUID().toString(), payslipId, in.kind(), in.type(), in.amountXaf(), in.reason(), blank(in.relatedPayslipId()), ctx.actorId(), now(), null, null, null));
            repo.insertAdjustment(ctx.tenantId(), a);
            recompute(ctx, before);
            events.publish(ctx, null, payslipId, "payslip", "workforce.payslip.adjusted", "{\"payslipId\":\"" + payslipId + "\",\"adjustmentId\":\"" + a.id() + "\"}");
            audit.record(ctx, null, "ADD_PAYROLL_ADJUSTMENT", payslipId, "Added " + a.type().db() + " " + a.kind().db() + " of " + a.amountXaf() + " XAF to payslip " + before.payslipNumber() + "; reason: " + cut(a.reason()));
            remember(ctx, key, material, a.id());
            return a;
        });
    }

    /** Removes (records the removal of) an adjustment line of a DRAFT payslip, with a reason, and recomputes the payslip. */
    public Adjustment removeAdjustment(TenantContext ctx, String payslipId, String adjustmentId, long expectedVersion, String reason, String key) {
        requireRole(ctx, StaffService.ROLES);
        if (reason == null || reason.isBlank()) throw new WorkforceException(Kind.INVALID, "reason is required");
        if (reason.trim().length() > 500) throw new WorkforceException(Kind.INVALID, "the reason is at most 500 characters");
        String material = "payroll-adjustment-removal|" + payslipId + "|" + adjustmentId + "|" + expectedVersion + "|" + reason;
        return tx.execute(ctx, () -> {
            if (replay(ctx, key, material) != null) return repo.findAdjustment(ctx.tenantId(), adjustmentId).orElseThrow();
            Payslip before = draftForAdjustment(ctx, payslipId, expectedVersion);
            Adjustment a = repo.findAdjustment(ctx.tenantId(), adjustmentId).filter(x -> x.payslipId().equals(payslipId)).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "adjustment not found"));
            if (!a.active()) throw new WorkforceException(Kind.STATE_CONFLICT, "the adjustment was already removed");
            if (!repo.removeAdjustment(ctx.tenantId(), adjustmentId, ctx.actorId(), now(), reason.trim())) throw new WorkforceException(Kind.STATE_CONFLICT, "the adjustment was already removed");
            recompute(ctx, before);
            events.publish(ctx, null, payslipId, "payslip", "workforce.payslip.adjusted", "{\"payslipId\":\"" + payslipId + "\",\"removedAdjustmentId\":\"" + adjustmentId + "\"}");
            audit.record(ctx, null, "REMOVE_PAYROLL_ADJUSTMENT", payslipId, "Removed " + a.type().db() + " " + a.kind().db() + " of " + a.amountXaf() + " XAF from payslip " + before.payslipNumber() + "; reason: " + cut(reason.trim()));
            remember(ctx, key, material, adjustmentId);
            return repo.findAdjustment(ctx.tenantId(), adjustmentId).orElseThrow();
        });
    }

    private Payslip draftForAdjustment(TenantContext ctx, String payslipId, long expectedVersion) {
        Payslip p = loadPayslip(ctx, payslipId, true);
        if (p.version() != expectedVersion) throw new WorkforceException(Kind.VERSION_CONFLICT, "payslip version is " + p.version() + ", not " + expectedVersion);
        if (p.status() != PayslipStatus.DRAFT) throw new WorkforceException(Kind.STATE_CONFLICT, "adjustments change only while the payslip is draft; reject it (before payment) or adjust the next run (after payment)");
        return p;
    }

    private void recompute(TenantContext ctx, Payslip before) {
        long earn = 0, ded = 0;
        for (Adjustment a : repo.adjustments(ctx.tenantId(), before.id())) {
            if (!a.active()) continue;
            if (a.kind() == AdjustmentKind.EARNING) earn = Math.addExact(earn, a.amountXaf()); else ded = Math.addExact(ded, a.amountXaf());
        }
        long e = earn, d = ded;
        Payslip after = valid(() -> before.withAdjustments(parameters.effectiveFor(YearMonth.parse(before.periodMonth())), e, d));
        if (!repo.savePayslipAmounts(ctx.tenantId(), before, after)) throw new WorkforceException(Kind.VERSION_CONFLICT, "payslip changed concurrently");
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------
    private RunWithTotals withTotals(TenantContext ctx, Run r) {
        return new RunWithTotals(r, r.frozenTotals() != null ? r.frozenTotals() : repo.runTotals(ctx.tenantId(), r.id()));
    }

    private Run loadRun(TenantContext ctx, String id, boolean forUpdate) {
        Run r = repo.findRun(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "payroll run not found"));
        if (r.facilityId() != null && !ctx.canAccessFacility(r.facilityId())) throw new WorkforceException(Kind.NOT_FOUND, "payroll run not found");
        return r;
    }

    private Payslip loadPayslip(TenantContext ctx, String id, boolean forUpdate) {
        return repo.findPayslip(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "payslip not found"));
    }

    private String replay(TenantContext ctx, String key, String material) {
        if (key == null || idempotency == null) return null;
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return null;
        if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new WorkforceException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return prior.get().resultId();
    }

    private void remember(TenantContext ctx, String key, String material, String resultId) {
        if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), resultId);
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try { return s.get(); }
        catch (SeparationOfDutiesException e) { throw new WorkforceException(Kind.SEPARATION_OF_DUTIES, e.getMessage()); }
        catch (StaffValidationException e) { throw new WorkforceException(Kind.INVALID, e.getMessage()); }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String cut(String s) { return s.length() > 200 ? s.substring(0, 200) : s; }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new WorkforceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, java.util.Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new WorkforceException(Kind.FORBIDDEN, "role not permitted");
    }
}
