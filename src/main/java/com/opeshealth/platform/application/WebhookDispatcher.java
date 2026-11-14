package com.opeshealth.platform.application;

import com.opeshealth.platform.application.WebhookPorts.*;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.domain.WebhookRetryPolicy;
import com.opeshealth.platform.domain.WebhookSignature;
import com.opeshealth.platform.domain.WebhookUrlPolicy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fans outbox events out to matching subscriptions and delivers them (one tenant per call; RLS applies). At-least-once: receivers dedupe on
 * the event id ({@code Opes-Event-Id}). The HTTP call is made OUTSIDE any database transaction; a lease on {@code next_attempt_at} stops two
 * workers sending the same delivery. Payloads carry the envelope and the aggregate id only; no clinical or personal values (D115).
 */
public class WebhookDispatcher {
    public record Result(int queued, int delivered, int failed, int dead) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int FANOUT_BATCH = 200;

    private final TenantScopedTransactions tx;
    private final WebhookRepository repo;
    private final WebhookHttpClient http;
    private final SecretCipher cipher;
    private final WebhookUrlPolicy urlPolicy;
    private final WebhookRetryPolicy retry;
    private final TenantFeatureFlags flags;
    private final Clock clock;
    private final Duration fanOutLag;
    private final Duration lease;
    private final Duration httpTimeout;
    private final int batch;
    private final OpesMetrics metrics;

    public WebhookDispatcher(TenantScopedTransactions tx, WebhookRepository repo, WebhookHttpClient http, SecretCipher cipher, WebhookUrlPolicy urlPolicy,
            WebhookRetryPolicy retry, TenantFeatureFlags flags, Clock clock, Duration fanOutLag, Duration lease, Duration httpTimeout, int batch) {
        this(tx, repo, http, cipher, urlPolicy, retry, flags, clock, fanOutLag, lease, httpTimeout, batch, OpesMetrics.NOOP);
    }

    /** With metrics (D270): each delivery attempt counted as success, retry (will be retried) or failure (dead letter); no other tag. */
    public WebhookDispatcher(TenantScopedTransactions tx, WebhookRepository repo, WebhookHttpClient http, SecretCipher cipher, WebhookUrlPolicy urlPolicy,
            WebhookRetryPolicy retry, TenantFeatureFlags flags, Clock clock, Duration fanOutLag, Duration lease, Duration httpTimeout, int batch,
            OpesMetrics metrics) {
        this.metrics = metrics == null ? OpesMetrics.NOOP : metrics;
        this.tx = tx;
        this.repo = repo;
        this.http = http;
        this.cipher = cipher;
        this.urlPolicy = urlPolicy;
        this.retry = retry;
        this.flags = flags;
        this.clock = clock;
        this.fanOutLag = fanOutLag;
        this.lease = lease;
        this.httpTimeout = httpTimeout;
        this.batch = batch;
    }

    /** Fan-out then delivery for one tenant; a tenant with {@code api.webhooks} OFF is skipped entirely. */
    public Result runOnce(TenantContext ctx) {
        if (!flags.isEnabled(ctx, "api.webhooks")) return new Result(0, 0, 0, 0);
        int queued = fanOut(ctx);
        Result r = deliverDue(ctx);
        return new Result(queued, r.delivered(), r.failed(), r.dead());
    }

    /** Creates delivery rows for outbox events after the tenant's cursor that match an active subscription; returns how many were created. */
    public int fanOut(TenantContext ctx) {
        return tx.execute(ctx, () -> {
            String t = ctx.tenantId();
            Cursor cur = repo.cursor(t).orElse(null);
            if (cur == null) return 0; // no subscription was ever created
            Instant now = clock.instant();
            List<StoredSubscription> subs = repo.activeSubscriptions(t);
            List<EventEnvelope> events = repo.eventsAfter(t, cur, now.minus(fanOutLag), FANOUT_BATCH);
            int created = 0;
            for (EventEnvelope e : events) {
                for (StoredSubscription s : subs) {
                    if (!s.subscription().eventTypes().contains(e.eventType())) continue;
                    // a subscription only receives events from its own creation onwards
                    if (e.occurredAt().isBefore(s.subscription().createdAt())) continue;
                    if (repo.insertDelivery(t, UUID.randomUUID().toString(), s.subscription().id(), e, now)) created++;
                }
            }
            if (!events.isEmpty()) {
                EventEnvelope last = events.get(events.size() - 1);
                repo.setCursor(t, new Cursor(last.occurredAt(), last.eventId()));
            }
            return created;
        });
    }

    public Result deliverDue(TenantContext ctx) {
        Instant start = clock.instant();
        List<Due> due = tx.execute(ctx, () -> repo.claimDue(ctx.tenantId(), start, batch, start.plus(lease)));
        int ok = 0;
        int fail = 0;
        int dead = 0;
        for (Due d : due) {
            switch (deliverOne(ctx, d)) {
                case DELIVERED -> { ok++; metrics.webhookDelivery(OpesMetrics.WebhookOutcome.SUCCESS); }
                case DEAD -> { fail++; dead++; metrics.webhookDelivery(OpesMetrics.WebhookOutcome.FAILURE); }
                default -> { fail++; metrics.webhookDelivery(OpesMetrics.WebhookOutcome.RETRY); }
            }
        }
        return new Result(0, ok, fail, dead);
    }

    private DeliveryStatus deliverOne(TenantContext ctx, Due due) {
        Delivery d = due.delivery();
        Subscription sub = due.subscription().subscription();
        int attemptNo = d.attemptCount() + 1;
        Instant t0 = clock.instant();
        String outcome;
        Integer status = null;
        String error = null;
        EventEnvelope event = tx.execute(ctx, () -> repo.event(ctx.tenantId(), d.eventId()).orElse(null));
        if (event == null) {
            outcome = "blocked";
            error = "event no longer available";
        } else {
            try {
                var uri = urlPolicy.validate(sub.url()); // re-checked now: DNS may have changed since registration
                String body = body(ctx.tenantId(), event);
                String secret = cipher.decrypt(due.subscription().secretCiphertext());
                Map<String, String> headers = new LinkedHashMap<>();
                headers.put("Content-Type", "application/json");
                headers.put("User-Agent", "OPES-Webhooks/1");
                headers.put(WebhookSignature.HEADER, WebhookSignature.header(secret, t0, body));
                headers.put("Opes-Event-Id", event.eventId());
                headers.put("Opes-Event-Type", event.eventType());
                headers.put("Opes-Delivery-Id", d.id());
                var resp = http.post(uri, headers, body, httpTimeout);
                status = resp.statusCode();
                if (status >= 200 && status < 300) outcome = "success";
                else { outcome = "failure"; error = "receiver answered HTTP " + status; }
            } catch (WebhookUrlPolicy.Rejected r) {
                outcome = "blocked";
                error = "target refused: " + r.getMessage();
            } catch (TransportException | IllegalStateException e) {
                outcome = "failure";
                error = e instanceof TransportException ? e.getMessage() : "internal error preparing the request";
            }
        }
        Instant t1 = clock.instant();
        int ms = (int) Math.min(Integer.MAX_VALUE, Duration.between(t0, t1).toMillis());
        String err = error == null ? null : error.substring(0, Math.min(error.length(), 300));
        boolean success = outcome.equals("success");
        int cycle = success ? d.cycleAttempts() : d.cycleAttempts() + 1;
        DeliveryStatus next;
        Instant nextAt = null;
        if (success) next = DeliveryStatus.DELIVERED;
        else if (event == null || retry.exhausted(cycle)) next = DeliveryStatus.DEAD;
        else { next = DeliveryStatus.RETRYING; nextAt = t1.plus(retry.delayAfterFailure(cycle)); }
        final Integer sc = status;
        final String outcomeF = outcome;
        final DeliveryStatus nextF = next;
        final Instant nextAtF = nextAt;
        tx.execute(ctx, () -> {
            repo.recordAttempt(ctx.tenantId(), d.id(), attemptNo, t1, outcomeF, sc, err, ms);
            repo.updateDelivery(ctx.tenantId(), d.id(), nextF, attemptNo, cycle, nextAtF, sc, err, t1);
            return null;
        });
        return next;
    }

    /** Envelope plus aggregate id; NO payload values from the outbox row (IDs/metadata only). */
    static String body(String tenantId, EventEnvelope e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.eventId());
        m.put("type", e.eventType());
        m.put("schemaVersion", e.schemaVersion());
        m.put("occurredAt", e.occurredAt().toString());
        m.put("tenantId", tenantId);
        m.put("facilityId", e.facilityId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("aggregateType", e.aggregateType());
        data.put("aggregateId", e.aggregateId());
        m.put("data", data);
        return JSON.writeValueAsString(m);
    }

    /** For tests and operators: the worker identity used for background runs. */
    public static TenantContext workerContext(String tenantId) { return new TenantContext(tenantId, Set.of(TenantContext.ALL_FACILITIES), "system:webhook-worker", Set.of(), false); }
}
