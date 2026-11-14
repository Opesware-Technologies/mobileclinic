package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.WebhookException;
import com.opeshealth.platform.application.WebhookException.Kind;
import com.opeshealth.platform.application.WebhookPorts.*;
import com.opeshealth.platform.application.WebhookService;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Webhook subscriptions and delivery log. Per-tenant flag {@code api.webhooks} (default OFF => 404). The signing secret appears only in create/rotate responses. */
@RestController
@RequestMapping("/api/v1/platform/webhooks")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WebhooksController {
    public static final String FLAG = "api.webhooks";

    public record SubscriptionRequest(String url, List<String> eventTypes, String description, String status) {}

    public record SubscriptionView(String id, String url, List<String> eventTypes, String description, String status, String secretFingerprint, long version,
            String createdBy, Instant createdAt, Instant updatedAt) {}

    /** {@code secret} is the clear signing secret, returned exactly once; null on an idempotent replay. */
    public record SubscriptionCreated(SubscriptionView subscription, String secret) {}

    public record SubscriptionPage(List<SubscriptionView> items, String nextCursor) {}

    public record DeliveryView(String id, String subscriptionId, String eventId, String eventType, String status, int attemptCount, Instant nextAttemptAt,
            Integer lastStatusCode, String lastError, Instant createdAt, Instant updatedAt) {}

    public record AttemptView(int attemptNo, Instant attemptedAt, String outcome, Integer statusCode, String error, Integer durationMs) {}

    public record DeliveryDetail(DeliveryView delivery, List<AttemptView> attempts) {}

    public record DeliveryPage(List<DeliveryView> items, String nextCursor) {}

    public record EventTypes(List<String> eventTypes) {}

    private final WebhookService service;
    private final TenantFeatureFlags flags;

    public WebhooksController(WebhookService service, TenantFeatureFlags flags) {
        this.service = service;
        this.flags = flags;
    }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new WebhookException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }

    static SubscriptionView view(Subscription s) {
        return new SubscriptionView(s.id(), s.url(), s.eventTypes(), s.description(), s.status().db(), s.secretFingerprint(), s.version(), s.createdBy(), s.createdAt(), s.updatedAt());
    }

    static DeliveryView view(Delivery d) {
        return new DeliveryView(d.id(), d.subscriptionId(), d.eventId(), d.eventType(), d.status().db(), d.attemptCount(), d.nextAttemptAt(), d.lastStatusCode(), d.lastError(), d.createdAt(), d.updatedAt());
    }

    private static <E> E parse(String v, java.util.function.Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException e) { throw new WebhookException(Kind.INVALID, "invalid " + what); }
    }

    @GetMapping("/event-types")
    public EventTypes eventTypes() {
        gate();
        return new EventTypes(service.eventTypes());
    }

    @PostMapping("/subscriptions")
    @ResponseStatus(HttpStatus.CREATED)
    public SubscriptionCreated create(@RequestBody SubscriptionRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        var c = service.create(ctx, new WebhookService.Input(in.url(), in.eventTypes(), in.description()), key);
        return new SubscriptionCreated(view(c.subscription()), c.secret());
    }

    @GetMapping("/subscriptions")
    public SubscriptionPage list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.list(gate(), cursor, bounded(limit));
        return new SubscriptionPage(p.items().stream().map(WebhooksController::view).toList(), p.nextCursor());
    }

    @GetMapping("/subscriptions/{id}")
    public SubscriptionView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    /** Full replacement of url, eventTypes, description and status (active|paused|disabled). There is no hard delete: disable a subscription. */
    @PutMapping("/subscriptions/{id}")
    public SubscriptionView update(@PathVariable String id, @RequestBody SubscriptionRequest in) {
        var ctx = gate();
        SubscriptionStatus status = in.status() == null ? SubscriptionStatus.ACTIVE : parse(in.status(), SubscriptionStatus::fromDb, "status");
        return view(service.update(ctx, id, new WebhookService.Input(in.url(), in.eventTypes(), in.description()), status));
    }

    @PostMapping("/subscriptions/{id}/rotate-secret")
    public SubscriptionCreated rotate(@PathVariable String id) {
        var c = service.rotateSecret(gate(), id);
        return new SubscriptionCreated(view(c.subscription()), c.secret());
    }

    @GetMapping("/deliveries")
    public DeliveryPage deliveries(@RequestParam(required = false) String subscriptionId, @RequestParam(required = false) String status,
            @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        var p = service.deliveries(ctx, subscriptionId, parse(status, DeliveryStatus::fromDb, "status"), cursor, bounded(limit));
        return new DeliveryPage(p.items().stream().map(WebhooksController::view).toList(), p.nextCursor());
    }

    @GetMapping("/deliveries/{id}")
    public DeliveryDetail delivery(@PathVariable String id) {
        var d = service.delivery(gate(), id);
        return new DeliveryDetail(view(d.delivery()), d.attempts().stream().map(a -> new AttemptView(a.attemptNo(), a.attemptedAt(), a.outcome(), a.statusCode(), a.error(), a.durationMs())).toList());
    }

    @PostMapping("/deliveries/{id}/redeliver")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public DeliveryView redeliver(@PathVariable String id) { return view(service.redeliver(gate(), id)); }
}
