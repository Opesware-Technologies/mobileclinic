package com.opeshealth.revenue_cycle.infrastructure.sync;

import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncModuleGate;
import com.opeshealth.platform.application.SyncPayloads;
import com.opeshealth.platform.application.SyncRejectedException;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.BillingService;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.domain.Billing.Category;
import com.opeshealth.revenue_cycle.domain.Billing.Line;
import com.opeshealth.revenue_cycle.domain.Billing.Method;
import com.opeshealth.revenue_cycle.domain.Billing.Status;
import java.time.LocalDate;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline-sync handlers for invoices and payments (D123-D125). Both are financial records: CREATE-ONLY (the recordId is the idempotency key), DELETE refused
 * (an invoice is voided and a payment reversed through the REST API, never deleted), and both entities are on the review list, so a version mismatch goes to
 * the human review queue instead of a client-side merge. Money: subtotal, total, balance and status are ALWAYS computed by the server from the lines, tax and
 * discount; a payload that also carries {@code subtotal}/{@code totalAmount}/{@code balanceDue} with a different figure is REJECTED (the offline screen showed
 * the cashier a wrong amount). Invoice number, payment number, actor, timestamps and cashier shift are server-owned. Gated by {@code api.revenue_cycle}.
 * The service MUST be built with {@code CallerTransaction}.
 */
public final class RevenueSyncHandlers {
    private RevenueSyncHandlers() {}

    public static final String FLAG = "api.revenue_cycle";

    public record LineSync(String description, Integer quantity, Long unitPrice, String category) {}
    public record InvoiceSync(String patientId, String dueDate, String status, List<LineSync> lines, Long tax, Long discount, String insurancePolicyId,
                              Long subtotal, Long totalAmount, Long balanceDue) {}
    public record PaymentSync(String invoiceId, Long amount, String method, String provider, String reference) {}

    public static List<EntitySyncHandler> of(BillingService service, JsonMapper mapper, TenantFeatureFlags flags) {
        return List.of(new InvoiceHandler(service, mapper, flags), new PaymentHandler(service, mapper, flags));
    }

    static final class InvoiceHandler implements EntitySyncHandler {
        private final BillingService service;
        private final JsonMapper mapper;
        private final TenantFeatureFlags flags;

        InvoiceHandler(BillingService service, JsonMapper mapper, TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "invoice"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            SyncModuleGate.require(flags, ctx, FLAG);
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("financial records cannot be deleted");
            InvoiceSync in = SyncPayloads.parse(mapper, c.payloadJson(), InvoiceSync.class);
            LocalDate due;
            try {
                due = in.dueDate() == null ? null : LocalDate.parse(in.dueDate());
            } catch (RuntimeException e) {
                throw new SyncRejectedException("invalid dueDate");
            }
            if (in.lines() == null || in.lines().isEmpty()) throw new SyncRejectedException("an invoice needs at least one line");
            List<Line> lines;
            try {
                lines = in.lines().stream().map(l -> new Line(l.description(), l.quantity() == null ? 0 : l.quantity(), l.unitPrice() == null ? -1 : l.unitPrice(),
                        SyncPayloads.vocab(l.category(), Category::fromDb, "category"))).toList();
            } catch (SyncRejectedException e) {
                throw e;
            } catch (RuntimeException e) {
                throw new SyncRejectedException(e.getMessage() == null ? "invalid line" : e.getMessage());
            }
            long tax = in.tax() == null ? 0 : in.tax(), discount = in.discount() == null ? 0 : in.discount();
            long subtotal, total;
            try {
                subtotal = lines.stream().mapToLong(Line::total).reduce(0, Math::addExact);
                total = Math.subtractExact(Math.addExact(subtotal, tax), discount);
            } catch (ArithmeticException e) {
                throw new SyncRejectedException("amount too large");
            }
            if (in.subtotal() != null && in.subtotal() != subtotal) throw new SyncRejectedException("client subtotal does not match the server computation (" + subtotal + ")");
            if (in.totalAmount() != null && in.totalAmount() != total) throw new SyncRejectedException("client total does not match the server computation (" + total + ")");
            if (in.balanceDue() != null && in.balanceDue() != total) throw new SyncRejectedException("a new invoice owes its whole total (" + total + ")");
            Status status = SyncPayloads.vocab(in.status(), Status::fromDb, "status");
            SyncPayloads.run(() -> service.createInvoice(ctx, new BillingService.InvoiceInput(in.patientId(), due, status, lines, tax, discount, in.insurancePolicyId()), "sync:invoice:" + c.recordId()),
                    RevenueException.class);
        }
    }

    static final class PaymentHandler implements EntitySyncHandler {
        private final BillingService service;
        private final JsonMapper mapper;
        private final TenantFeatureFlags flags;

        PaymentHandler(BillingService service, JsonMapper mapper, TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "payment"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            SyncModuleGate.require(flags, ctx, FLAG);
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("financial records cannot be deleted");
            PaymentSync in = SyncPayloads.parse(mapper, c.payloadJson(), PaymentSync.class);
            if (in.invoiceId() == null || in.invoiceId().isBlank()) throw new SyncRejectedException("invoiceId is required");
            if (in.amount() == null) throw new SyncRejectedException("amount is required");
            Method method = SyncPayloads.vocab(in.method(), Method::fromDb, "method");
            SyncPayloads.run(() -> service.recordPayment(ctx, new BillingService.PaymentInput(in.invoiceId(), in.amount(), method, in.provider(), in.reference()), "sync:payment:" + c.recordId()),
                    RevenueException.class);
        }
    }
}
