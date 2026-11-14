package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.revenue_cycle.api.GatewayDtos.*;
import com.opeshealth.revenue_cycle.application.GatewayService;
import com.opeshealth.revenue_cycle.domain.Gateways;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Mobile-money gateway configuration records, ping and the append-only gateway log (module 53, D400-D409). Gated by api.revenue_cycle (default OFF => 404). Never contacts a provider. */
@RestController
@RequestMapping("/api/v1/revenue-cycle")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PaymentGatewaysController extends RevenueApi {
    private final GatewayService service;

    public PaymentGatewaysController(GatewayService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    @GetMapping("/payment-gateways")
    public GatewayPage list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), cursor, bounded(limit));
        return new GatewayPage(page.items().stream().map(GatewayDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/payment-gateways/{id}")
    public GatewayView get(@PathVariable String id) { return GatewayDtos.view(service.get(gate(), id)); }

    @PostMapping("/payment-gateways")
    @ResponseStatus(HttpStatus.CREATED)
    public GatewayView create(@RequestBody GatewayRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWriteRole(ctx);
        requireKey(key);
        return GatewayDtos.view(service.create(ctx, new GatewayService.GatewayInput(in.provider(), in.environment(), in.apiEndpoint(), in.merchantCode(), in.callbackWebhookUrl(), in.scopes(), in.disbursementEnabled(),
                in.primaryKeyRef(), in.secondaryKeyRef()), key));
    }

    @PutMapping("/payment-gateways/{id}")
    public GatewayView update(@PathVariable String id, @RequestBody GatewayUpdateRequest in) {
        return GatewayDtos.view(service.update(gate(), id, new Gateways.Update(in.version() == null ? -1 : in.version(), in.environment(), in.apiEndpoint(), in.merchantCode(), in.callbackWebhookUrl(), in.scopes(), in.isActive(), in.disbursementEnabled(),
                in.primaryKeyRef(), in.secondaryKeyRef())));
    }

    /** Fails closed: reports offline; no provider is contacted. */
    @PostMapping("/payment-gateways/{id}/ping")
    public PingView ping(@PathVariable String id) {
        var r = service.ping(gate(), id);
        return new PingView(r.status(), r.reason(), r.pingedAt().toString(), GatewayDtos.view(r.gateway()));
    }

    @GetMapping("/gateway-logs")
    public GatewayLogPage logs(@RequestParam(required = false) String provider, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return GatewayDtos.view(service.logs(gate(), provider, cursor, bounded(limit)));
    }

    @PostMapping("/gateway-logs")
    @ResponseStatus(HttpStatus.CREATED)
    public GatewayLogView record(@RequestBody GatewayLogRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireLogRole(ctx);
        requireKey(key);
        return GatewayDtos.view(service.recordLog(ctx, new GatewayService.LogInput(in.provider(), in.scope(), in.endpoint(), in.httpStatus() == null ? 0 : in.httpStatus(), in.phone(), in.amount() == null ? -1 : in.amount(), in.reference(), in.transactionStatus(), in.rawResponseSnippet()), key));
    }
}
