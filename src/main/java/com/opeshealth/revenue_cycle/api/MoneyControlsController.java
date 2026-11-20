package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.revenue_cycle.api.RevenueDtos.PaymentView;
import com.opeshealth.revenue_cycle.application.MoneyControls;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** W4 money rules: refunds with dual control, manual mobile-money reconciliation, and the per-tenant switch. Values stay clinic data. */
@RestController
@RequestMapping("/api/v1/revenue-cycle")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MoneyControlsController extends RevenueApi {
    public record RefundRequest(String paymentId, Long amount, String reason, String reasonCategory) {}
    public record RefundDecisionRequest(String decision, String reason) {}
    /** reason and decisionReason are null (redacted = true) for a finance-only (accountant) reader, who sees reasonCategory instead. */
    public record RefundView(String id, String facilityId, String paymentId, String invoiceId, long amount, String reason, String status, String requestedBy, Instant requestedAt, String decidedBy, Instant decidedAt, String decisionReason,
                             String reasonCategory, boolean redacted) {}
    public record RefundPage(List<RefundView> items, String nextCursor) {}
    public record ReconcileRequest(String statementReference, String note) {}
    public record ReconciliationView(String paymentId, String statementReference, String note, String reconciledBy, Instant reconciledAt) {}
    public record PendingPage(List<PaymentView> items) {}
    public record MoneyRulesRequest(Boolean enforce, String reason) {}
    public record MoneyRulesView(boolean enforced, boolean tenantSet, String updatedBy, Instant updatedAt) {}

    private final MoneyControls service;

    public MoneyControlsController(MoneyControls service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping("/refunds")
    @ResponseStatus(HttpStatus.CREATED)
    public RefundView request(@RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireRefundRequester(ctx);                                                                 // role before the body is parsed
        RefundRequest in = read(raw, RefundRequest.class);
        return view(ctx, service.requestRefund(ctx, in.paymentId(), in.amount(), in.reason(), in.reasonCategory(), key));
    }

    @PostMapping("/refunds/{id}/decision")
    public RefundView decide(@PathVariable String id, @RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireSupervisor(ctx);                                                                     // role before the body is parsed
        RefundDecisionRequest in = read(raw, RefundDecisionRequest.class);
        boolean approve;
        if ("approve".equals(in.decision())) approve = true;
        else if ("reject".equals(in.decision())) approve = false;
        else throw new RevenueException(Kind.INVALID, "decision must be approve or reject");
        return view(ctx, service.decideRefund(ctx, id, approve, in.reason(), key));
    }

    @GetMapping("/refunds/{id}")
    public RefundView get(@PathVariable String id) { var ctx = gate(); return view(ctx, service.getRefund(ctx, id)); }

    @GetMapping("/refunds")
    public RefundPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        if (status != null && !List.of("requested", "approved", "rejected").contains(status)) throw new RevenueException(Kind.INVALID, "invalid status");
        var ctx = gate();
        var p = service.refunds(ctx, status, cursor, limit);
        return new RefundPage(p.items().stream().map(r -> view(ctx, r)).toList(), p.nextCursor());
    }

    @PostMapping("/payments/{id}/reconciliation")
    @ResponseStatus(HttpStatus.CREATED)
    public ReconciliationView reconcile(@PathVariable String id, @RequestBody ReconcileRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var r = service.reconcile(gate(), id, in.statementReference(), in.note(), key);
        return new ReconciliationView(r.paymentId(), r.statementReference(), r.note(), r.reconciledBy(), r.reconciledAt());
    }

    @GetMapping("/reconciliations/pending")
    public PendingPage pending(@RequestParam(defaultValue = "50") int limit) {
        return new PendingPage(service.unreconciled(gate(), limit).items().stream().map(RevenueDtos::view).toList());
    }

    @GetMapping("/money-rules")
    public MoneyRulesView rules() { var r = service.rules(gate()); return new MoneyRulesView(r.enforced(), r.tenantSet(), r.updatedBy(), r.updatedAt()); }

    @PutMapping("/money-rules")
    public MoneyRulesView setRules(@RequestBody MoneyRulesRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var r = service.setRules(gate(), in.enforce(), in.reason(), key);
        return new MoneyRulesView(r.enforced(), r.tenantSet(), r.updatedBy(), r.updatedAt());
    }

    /** Minimum necessary: an accountant-only reader gets the reason category, not the free text (admin and cashier keep the full view). */
    private static RefundView view(com.opeshealth.platform.domain.TenantContext ctx, MoneyControls.Refund full) {
        boolean finance = com.opeshealth.revenue_cycle.application.FinanceProjection.financeOnly(ctx);
        var r = finance ? full.forFinance() : full;
        return new RefundView(r.id(), r.facilityId(), r.paymentId(), r.invoiceId(), r.amount(), r.reason(), r.status(), r.requestedBy(), r.requestedAt(), r.decidedBy(), r.decidedAt(), r.decisionReason(), r.reasonCategory(), finance);
    }
}
