package com.opeshealth.revenue_cycle.api;

import com.opeshealth.revenue_cycle.application.BillingPortalService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;


/** Patient portal reads (role patient only; the role is checked before anything else). The caller's own issued invoices (drafts are not shown) and the payments recorded against them; amounts are minor units as everywhere in revenue_cycle. Flag api.revenue_cycle (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/revenue-cycle/portal/patients/{patientId}")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class BillingPortalController extends RevenueApi {
    private final BillingPortalService service;

    public BillingPortalController(BillingPortalService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    private TenantContext portalGate() { TenantContext ctx = gate(); service.authorize(ctx); return ctx; }

    @GetMapping("/invoices")
    public BillingPortalService.Page<BillingPortalService.Invoice> invoices(@PathVariable String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.invoices(portalGate(), patientId, cursor, limit);
    }

    @GetMapping("/payments")
    public BillingPortalService.Page<BillingPortalService.Payment> payments(@PathVariable String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.payments(portalGate(), patientId, cursor, limit);
    }

}
