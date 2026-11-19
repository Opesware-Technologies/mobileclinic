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
    private final TenantFeatureFlags flags;
    private final org.springframework.beans.factory.ObjectProvider<com.opeshealth.revenue_cycle.application.payments.CollectionService> collections;

    public record MobileMoneyBody(Long amount, String provider, String payerPhone) {}

    public BillingPortalController(BillingPortalService service, TenantFeatureFlags flags,
                                   org.springframework.beans.factory.ObjectProvider<com.opeshealth.revenue_cycle.application.payments.CollectionService> collections) {
        super(flags); this.service = service; this.flags = flags; this.collections = collections;
    }

    private TenantContext portalGate() { TenantContext ctx = gate(); service.authorize(ctx); return ctx; }

    @GetMapping("/invoices")
    public BillingPortalService.Page<BillingPortalService.Invoice> invoices(@PathVariable String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.invoices(portalGate(), patientId, cursor, limit);
    }

    @GetMapping("/payments")
    public BillingPortalService.Page<BillingPortalService.Payment> payments(@PathVariable String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.payments(portalGate(), patientId, cursor, limit);
    }


    @GetMapping("/invoices/{invoiceId}")
    public BillingPortalService.InvoiceDetail invoice(@PathVariable String patientId, @PathVariable String invoiceId) { return service.invoice(portalGate(), patientId, invoiceId); }

    /**
     * Starts a mobile-money collection for one of the caller's OWN invoices through the existing payment-provider port. 202 with the collection 'pending' (or
     * 'failed' when the provider refused); the payment exists only after the provider confirms. Needs flags api.revenue_cycle AND api.provider_adapters.
     */
    @PostMapping("/invoices/{invoiceId}/mobile-money-payments")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.ACCEPTED)
    public PaymentCollectionsController.CollectionView payByMobileMoney(@PathVariable String patientId, @PathVariable String invoiceId, @RequestBody(required = false) MobileMoneyBody b,
                                                                          @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = portalGate();
        if (!flags.isEnabled(ctx, PaymentCollectionsController.FLAG)) throw new com.opeshealth.revenue_cycle.application.RevenueException(com.opeshealth.revenue_cycle.application.RevenueException.Kind.NOT_FOUND, "module API not enabled for this tenant");
        var svc = collections.getIfAvailable();
        if (svc == null) throw new com.opeshealth.revenue_cycle.application.RevenueException(com.opeshealth.revenue_cycle.application.RevenueException.Kind.NOT_FOUND, "mobile money is not configured");
        if (b == null || b.amount() == null || b.provider() == null || b.payerPhone() == null) throw new com.opeshealth.revenue_cycle.application.RevenueException(com.opeshealth.revenue_cycle.application.RevenueException.Kind.INVALID, "amount, provider and payerPhone are required");
        return PaymentCollectionsController.view(svc.requestForPatient(ctx, patientId, invoiceId, b.amount(), b.provider(), b.payerPhone(), key, service.links()));
    }

    @GetMapping("/invoices/{invoiceId}/mobile-money-payments/{id}")
    public PaymentCollectionsController.CollectionView mobileMoneyStatus(@PathVariable String patientId, @PathVariable String invoiceId, @PathVariable String id) {
        TenantContext ctx = portalGate();
        if (!flags.isEnabled(ctx, PaymentCollectionsController.FLAG)) throw new com.opeshealth.revenue_cycle.application.RevenueException(com.opeshealth.revenue_cycle.application.RevenueException.Kind.NOT_FOUND, "module API not enabled for this tenant");
        var svc = collections.getIfAvailable();
        if (svc == null) throw new com.opeshealth.revenue_cycle.application.RevenueException(com.opeshealth.revenue_cycle.application.RevenueException.Kind.NOT_FOUND, "mobile money is not configured");
        return PaymentCollectionsController.view(svc.getForPatient(ctx, patientId, invoiceId, id, service.links()));
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(com.opeshealth.revenue_cycle.application.payments.CollectionService.CollectionUnavailable.class)
    org.springframework.http.ProblemDetail unavailable(com.opeshealth.revenue_cycle.application.payments.CollectionService.CollectionUnavailable e) {
        var p = org.springframework.http.ProblemDetail.forStatusAndDetail(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "payment provider unavailable; the collection remains pending");
        p.setTitle("Service Unavailable");
        return p;
    }
}
