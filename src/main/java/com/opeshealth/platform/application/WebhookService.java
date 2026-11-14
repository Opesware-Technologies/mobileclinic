package com.opeshealth.platform.application;

import com.opeshealth.platform.application.WebhookException.Kind;
import com.opeshealth.platform.application.WebhookPorts.*;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.domain.WebhookUrlPolicy;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Per-tenant webhook subscriptions and delivery log administration. Roles are placeholders (admin only; owner to confirm, see
 * docs/API_PRODUCT_OWNER_INPUTS.md). The signing secret is generated here, stored encrypted, and returned ONCE (creation or rotation).
 */
public class WebhookService {
    static final Set<String> ROLES = Set.of("admin");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_EVENT_TYPES = 100;

    public record Created(Subscription subscription, String secret) {}

    public record Input(String url, List<String> eventTypes, String description) {}

    public record Detail(Delivery delivery, List<Attempt> attempts) {}

    private final TenantScopedTransactions tx;
    private final WebhookRepository repo;
    private final WebhookUrlPolicy urlPolicy;
    private final SecretCipher cipher;
    private final WebhookEventCatalogue catalogue;
    private final IdempotencyKeys idem;
    private final Clock clock;

    public WebhookService(TenantScopedTransactions tx, WebhookRepository repo, WebhookUrlPolicy urlPolicy, SecretCipher cipher,
            WebhookEventCatalogue catalogue, IdempotencyKeys idem, Clock clock) {
        this.tx = tx;
        this.repo = repo;
        this.urlPolicy = urlPolicy;
        this.cipher = cipher;
        this.catalogue = catalogue;
        this.idem = idem;
        this.clock = clock;
    }

    private static void requireRole(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new WebhookException(Kind.FORBIDDEN, "role not permitted to manage webhooks");
    }

    private String validUrl(String url) {
        try {
            return urlPolicy.validate(url).toString();
        } catch (WebhookUrlPolicy.Rejected r) {
            throw new WebhookException(Kind.INVALID, r.getMessage());
        }
    }

    private List<String> validTypes(List<String> in) {
        if (in == null || in.isEmpty()) throw new WebhookException(Kind.INVALID, "eventTypes must list at least one event type");
        if (in.size() > MAX_EVENT_TYPES) throw new WebhookException(Kind.INVALID, "too many event types");
        Set<String> out = new LinkedHashSet<>();
        for (String t : in) {
            if (t == null || !catalogue.contains(t)) throw new WebhookException(Kind.INVALID, "unknown event type (see GET /api/v1/platform/webhooks/event-types)");
            out.add(t);
        }
        return List.copyOf(out);
    }

    private static String description(String d) {
        if (d != null && d.length() > 500) throw new WebhookException(Kind.INVALID, "description is limited to 500 characters");
        return d == null || d.isBlank() ? null : d;
    }

    static String newSecret() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return "whsec_" + HexFormat.of().formatHex(b);
    }

    static String fingerprint(String secret) { return IdempotencyKeys.sha256(secret).substring(0, 8); }

    /** @return the new subscription with its secret; on an idempotent replay the original subscription with {@code secret == null} (shown once). */
    public Created create(TenantContext ctx, Input in, String idempotencyKey) {
        requireRole(ctx);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new WebhookException(Kind.INVALID, "Idempotency-Key header is required");
        String url = validUrl(in.url());
        List<String> types = validTypes(in.eventTypes());
        String desc = description(in.description());
        String key = "webhook-sub:" + idempotencyKey;
        String hash = IdempotencyKeys.sha256(url + "|" + String.join(",", types) + "|" + desc);
        return tx.execute(ctx, () -> {
            var prior = idem.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new WebhookException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key was used with a different request");
                var s = repo.findSubscription(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new WebhookException(Kind.NOT_FOUND, "subscription not found"));
                return new Created(s.subscription(), null);
            }
            Instant now = clock.instant();
            String secret = newSecret();
            var sub = new Subscription(UUID.randomUUID().toString(), url, types, desc, SubscriptionStatus.ACTIVE, fingerprint(secret), 1, ctx.actorId(), now, now);
            repo.insertSubscription(ctx.tenantId(), sub, cipher.encrypt(secret));
            repo.ensureCursor(ctx.tenantId(), now);
            idem.remember(ctx.tenantId(), key, hash, sub.id());
            return new Created(sub, secret);
        });
    }

    public Subscription get(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> repo.findSubscription(ctx.tenantId(), id).orElseThrow(() -> new WebhookException(Kind.NOT_FOUND, "subscription not found")).subscription());
    }

    public Page<Subscription> list(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx);
        return tx.execute(ctx, () -> repo.listSubscriptions(ctx.tenantId(), cursor, limit));
    }

    /** Replaces url, event types, description and status (active|paused|disabled). Subscriptions are never hard-deleted: disable them. */
    public Subscription update(TenantContext ctx, String id, Input in, SubscriptionStatus status) {
        requireRole(ctx);
        String url = validUrl(in.url());
        List<String> types = validTypes(in.eventTypes());
        String desc = description(in.description());
        return tx.execute(ctx, () -> {
            if (!repo.updateSubscription(ctx.tenantId(), id, url, types, desc, status, clock.instant())) throw new WebhookException(Kind.NOT_FOUND, "subscription not found");
            return repo.findSubscription(ctx.tenantId(), id).orElseThrow().subscription();
        });
    }

    /** Issues a new secret (the old one stops working immediately) and returns it once. */
    public Created rotateSecret(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            String secret = newSecret();
            if (!repo.replaceSecret(ctx.tenantId(), id, cipher.encrypt(secret), fingerprint(secret), clock.instant())) throw new WebhookException(Kind.NOT_FOUND, "subscription not found");
            return new Created(repo.findSubscription(ctx.tenantId(), id).orElseThrow().subscription(), secret);
        });
    }

    public Page<Delivery> deliveries(TenantContext ctx, String subscriptionId, DeliveryStatus status, String cursor, int limit) {
        requireRole(ctx);
        return tx.execute(ctx, () -> repo.listDeliveries(ctx.tenantId(), subscriptionId, status, cursor, limit));
    }

    public Detail delivery(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            var d = repo.findDelivery(ctx.tenantId(), id).orElseThrow(() -> new WebhookException(Kind.NOT_FOUND, "delivery not found"));
            return new Detail(d, repo.attempts(ctx.tenantId(), id));
        });
    }

    /** Manual redelivery of a dead or delivered delivery (fresh retry cycle; the attempt log keeps every earlier attempt). */
    public Delivery redeliver(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            var d = repo.findDelivery(ctx.tenantId(), id).orElseThrow(() -> new WebhookException(Kind.NOT_FOUND, "delivery not found"));
            var sub = repo.findSubscription(ctx.tenantId(), d.subscriptionId()).orElseThrow();
            if (sub.subscription().status() != SubscriptionStatus.ACTIVE) throw new WebhookException(Kind.INVALID, "subscription is not active");
            if (!repo.requeue(ctx.tenantId(), id, clock.instant())) throw new WebhookException(Kind.CONFLICT, "delivery is already queued");
            return repo.findDelivery(ctx.tenantId(), id).orElseThrow();
        });
    }

    public List<String> eventTypes() { return catalogue.all(); }
}
