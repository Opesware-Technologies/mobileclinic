package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.revenue_cycle.api.RevenueDtos.*;
import com.opeshealth.revenue_cycle.application.BillingService;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Billing.Category;
import com.opeshealth.revenue_cycle.domain.Billing.Line;
import com.opeshealth.revenue_cycle.domain.Billing.Method;
import com.opeshealth.revenue_cycle.domain.Billing.Status;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/revenue-cycle/invoices")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class InvoicesController extends RevenueApi {
    private final BillingService service;

    public InvoicesController(BillingService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public InvoicePage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor,
                            @RequestParam(defaultValue = "50") int limit) {
        var page = service.invoices(gate(), patientId, parse(status, Status::fromDb, "status"), cursor, bounded(limit));
        return new InvoicePage(page.items().stream().map(RevenueDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/by-patient/{patientId}")
    public InvoicePage byPatient(@PathVariable String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.invoicesOfPatient(gate(), patientId, cursor, bounded(limit));
        return new InvoicePage(page.items().stream().map(RevenueDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public InvoiceView get(@PathVariable String id) { return RevenueDtos.view(service.getInvoice(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InvoiceView create(@RequestBody InvoiceRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        LocalDate due;
        try {
            due = in.dueDate() == null ? null : LocalDate.parse(in.dueDate());
        } catch (DateTimeParseException e) {
            throw new RevenueException(Kind.INVALID, "invalid dueDate");
        }
        List<Line> lines;
        try {
            lines = in.lines() == null ? List.of() : in.lines().stream().map(l -> new Line(l.description(), l.quantity(), l.unitPrice(), parse(l.category(), Category::fromDb, "category"))).toList();
        } catch (com.opeshealth.revenue_cycle.domain.Billing.BillingValidationException e) {
            throw new RevenueException(Kind.INVALID, e.getMessage());
        }
        var input = new BillingService.InvoiceInput(in.patientId(), due, parse(in.status(), Status::fromDb, "status"), lines, in.tax() == null ? 0 : in.tax(), in.discount() == null ? 0 : in.discount(), in.insurancePolicyId(), in.priceOverrideReason(),
                in.customerName(), in.facilityId());
        return RevenueDtos.view(service.createInvoice(ctx, input, key));
    }

    /** Prices one unpriced charge line of an open invoice (admin or cashier), audited and idempotent; the invoice total is recalculated in whole XAF (D764). */
    @PostMapping("/{id}/lines/{position}/price")
    public PricedLineView priceLine(@PathVariable String id, @PathVariable String position, @RequestBody PriceLineRequest in) {
        var ctx = gate();
        service.requirePriceRole(ctx);
        int at;
        try { at = Integer.parseInt(position); } catch (NumberFormatException e) { throw new RevenueException(Kind.NOT_FOUND, "invoice line not found"); }
        var price = in.unitPrice();
        if (price == null || price.isNull() || price.isMissingNode()) throw new RevenueException(Kind.INVALID, "unitPrice is required");
        if (!price.isIntegralNumber() || !price.canConvertToLong()) throw new RevenueException(Kind.INVALID, "unitPrice must be a whole number of XAF");
        var r = service.priceLine(ctx, id, at, price.asLong(), in.overrideReason());
        return new PricedLineView(RevenueDtos.view(r.invoice()), r.position(), r.replay());
    }

    @GetMapping("/{id}/payments")
    public PaymentPage payments(@PathVariable String id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        service.getInvoice(ctx, id);
        var page = service.payments(ctx, id, cursor, bounded(limit));
        return new PaymentPage(page.items().stream().map(RevenueDtos::view).toList(), page.nextCursor());
    }

    @PostMapping("/{id}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentView pay(@PathVariable String id, @RequestBody PaymentRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return RevenueDtos.view(service.recordPayment(ctx, new BillingService.PaymentInput(id, in.amount(), parse(in.method(), Method::fromDb, "method"), in.provider(), in.reference(), in.proofReference()), key));
    }
}
