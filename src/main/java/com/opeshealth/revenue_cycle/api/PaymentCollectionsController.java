package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.application.payments.CollectionService;
import com.opeshealth.revenue_cycle.application.payments.CollectionService.Collection;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;

/**
 * Mobile-money collections through a provider adapter (MTN MoMo request-to-pay, Orange Money web payment). A collection is 'pending' until the provider confirms; only then a payment
 * exists (see {@link CollectionService}). Roles admin|cashier (checked before the body). Per-tenant flag {@code api.provider_adapters}, default OFF (404).
 */
@RestController
@RequestMapping("/api/v1/revenue-cycle/payment-collections")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PaymentCollectionsController {
    static final String FLAG = "api.provider_adapters";

    public record CollectionRequestBody(String invoiceId, Long amount, String provider, String payerPhone) {}
    public record CollectionView(String id, String facilityId, String invoiceId, String provider, long amount, String currency, String payerMasked, String status, String providerTransactionId,
                                 String failureReason, String paymentId, String paymentUrl, String requestedBy, String requestedAt, String updatedAt) {}

    private final CollectionService service;
    private final TenantFeatureFlags flags;

    public PaymentCollectionsController(CollectionService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new RevenueException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static CollectionView view(Collection c) {
        return new CollectionView(c.id(), c.facilityId(), c.invoiceId(), c.provider(), c.amount(), c.currency(), c.payerMasked(), c.status(), c.providerTransactionId(), c.failureReason(), c.paymentId(), c.paymentUrl(),
                c.requestedBy(), c.requestedAt().toString(), c.updatedAt().toString());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CollectionView request(@RequestBody CollectionRequestBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        if (ctx.roles().stream().noneMatch(CollectionService.ROLES::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
        if (in == null || in.invoiceId() == null || in.amount() == null || in.provider() == null || in.payerPhone() == null) throw new RevenueException(Kind.INVALID, "invoiceId, amount, provider and payerPhone are required");
        return view(service.request(ctx, in.invoiceId(), in.amount(), in.provider(), in.payerPhone(), key));
    }

    @GetMapping("/{id}")
    public CollectionView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    /** Asks the provider for the authoritative status now (the callback does the same). Never accepts a client-supplied status. */
    @PostMapping("/{id}/refresh")
    public CollectionView refresh(@PathVariable String id) { return view(service.refresh(gate(), id)); }

    @ExceptionHandler(CollectionService.CollectionUnavailable.class)
    ProblemDetail unavailable(CollectionService.CollectionUnavailable e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "payment provider unavailable; the collection remains pending, refresh later");
        p.setTitle("Service Unavailable");
        return p;
    }
}
