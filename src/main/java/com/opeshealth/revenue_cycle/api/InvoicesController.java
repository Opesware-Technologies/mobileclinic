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
        var input = new BillingService.InvoiceInput(in.patientId(), due, parse(in.status(), Status::fromDb, "status"), lines, in.tax() == null ? 0 : in.tax(), in.discount() == null ? 0 : in.discount(), in.insurancePolicyId());
        return RevenueDtos.view(service.createInvoice(ctx, input, key));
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
        return RevenueDtos.view(service.recordPayment(ctx, new BillingService.PaymentInput(id, in.amount(), parse(in.method(), Method::fromDb, "method"), in.provider(), in.reference()), key));
    }
}
