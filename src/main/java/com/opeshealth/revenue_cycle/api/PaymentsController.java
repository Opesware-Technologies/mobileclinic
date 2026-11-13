package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.revenue_cycle.api.RevenueDtos.*;
import com.opeshealth.revenue_cycle.application.BillingService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/revenue-cycle/payments")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PaymentsController extends RevenueApi {
    private final BillingService service;

    public PaymentsController(BillingService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public PaymentPage list(@RequestParam(required = false) String invoiceId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.payments(gate(), invoiceId, cursor, bounded(limit));
        return new PaymentPage(page.items().stream().map(RevenueDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public PaymentView get(@PathVariable String id) { return RevenueDtos.view(service.getPayment(gate(), id)); }
}
