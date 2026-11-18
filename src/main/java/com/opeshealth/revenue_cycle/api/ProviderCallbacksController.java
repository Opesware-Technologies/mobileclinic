package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.SecretResolver;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.WebhookSignatures;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.payments.CollectionService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/**
 * Public receiver for mobile-money provider callbacks (MTN MoMo callback PUT/POST, Orange notif_url POST). Unauthenticated by design (the provider has no token of ours), therefore:
 * 1. authenticity: either the URL capability token {@code ?sig=} (HMAC of tenant+collection, set by us when the callback URL was registered) or a timestamped HMAC header pair from a signing
 *    relay ({@code X-Opes-Timestamp}, {@code X-Opes-Signature} = HMAC(ts."pay:tenant:collection".body), 5 minute window); anything else is 401. 2. Orange additionally echoes {@code notif_token}, compared to the stored hash.
 * 3. replay: a callback already accepted (same hash of provider, collection, timestamp and body) is acknowledged and NOT processed again. 4. the body decides nothing: the provider is asked
 * for the authoritative status and only a provider-confirmed SUCCESS records a payment. Per-tenant flag {@code api.provider_adapters} (default OFF => 404).
 */
@RestController
@RequestMapping("/api/v1/provider-callbacks/payments")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ProviderCallbacksController {
    static final String FLAG = "api.provider_adapters";
    private static final Duration WINDOW = Duration.ofMinutes(5);

    private final CollectionService collections;
    private final TenantFeatureFlags flags;
    private final SecretResolver secrets;
    private final JdbcTemplate jdbc;
    private final com.opeshealth.platform.application.TenantScopedTransactions tx;
    private final Clock clock;
    private final String secretRef;

    public ProviderCallbacksController(CollectionService collections, TenantFeatureFlags flags, SecretResolver secrets, JdbcTemplate jdbc, com.opeshealth.platform.application.TenantScopedTransactions tx, Clock clock,
            @Value("${opes.payments.webhook-secret-ref:OPES_PAYMENTS_WEBHOOK_SECRET}") String secretRef) {
        this.collections = collections; this.flags = flags; this.secrets = secrets; this.jdbc = jdbc; this.tx = tx; this.clock = clock; this.secretRef = secretRef;
    }

    @PostMapping(path = "/{tenantId}/{collectionId}", consumes = MediaType.ALL_VALUE)
    public ResponseEntity<?> postCallback(@PathVariable String tenantId, @PathVariable String collectionId, @RequestParam(required = false) String sig,
            @RequestHeader(value = "X-Opes-Timestamp", required = false) String ts, @RequestHeader(value = "X-Opes-Signature", required = false) String hsig, @RequestBody(required = false) String body) { return handle(tenantId, collectionId, sig, ts, hsig, body); }

    @PutMapping(path = "/{tenantId}/{collectionId}", consumes = MediaType.ALL_VALUE)   // MTN MoMo calls its callback with PUT
    public ResponseEntity<?> putCallback(@PathVariable String tenantId, @PathVariable String collectionId, @RequestParam(required = false) String sig,
            @RequestHeader(value = "X-Opes-Timestamp", required = false) String ts, @RequestHeader(value = "X-Opes-Signature", required = false) String hsig, @RequestBody(required = false) String body) { return handle(tenantId, collectionId, sig, ts, hsig, body); }

    /** Identifiers we issue are UUIDs/short slugs; anything else is refused before any secret, database or provider work (cheap rejection, rate-limit friendly). */
    static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private ResponseEntity<?> handle(String tenantId, String collectionId, String sig, String ts, String hsig, String rawBody) {
        // Every refusal before the authenticity check is the same 401, so an unauthenticated caller learns nothing about tenants or collections.
        if (tenantId == null || collectionId == null || !ID.matcher(tenantId).matches() || !ID.matcher(collectionId).matches()) return unauthorized();
        String body = rawBody == null ? "" : rawBody;
        String secret;
        try { secret = secrets.resolve(secretRef); } catch (IllegalStateException e) { return problem(HttpStatus.SERVICE_UNAVAILABLE, "webhook secret is not configured"); }
        Instant now = Instant.now(clock);
        String subject = "pay:" + tenantId + ":" + collectionId;
        boolean ok = (sig != null && WebhookSignatures.verifyUrlToken(secret, subject, sig))
                || WebhookSignatures.verifyTimestamped(secret, subject, ts, hsig, body, now, WINDOW);
        if (!ok) return unauthorized();
        // Authenticated from here on: the tenant is the one bound into the verified token/signature; every query runs in that tenant's RLS transaction.
        var sys = CollectionService.systemContext(tenantId);
        if (!flags.isEnabled(sys, FLAG)) return notFound();
        String key = WebhookSignatures.sha256Hex(collectionId + "|" + (ts == null ? "" : ts) + "|" + body);
        boolean seen = Boolean.TRUE.equals(tx.execute(sys, () -> jdbc.queryForObject("select exists (select 1 from revenue_cycle.provider_webhook_event where tenant_id = ? and event_key = ?)", Boolean.class, tenantId, key)));
        if (seen) return ResponseEntity.ok(Map.of("status", "duplicate"));
        try {
            var c0 = collections.get(sys, collectionId);
            if (c0.provider().startsWith("Orange")) {   // Orange echoes the notif_token returned at initiation
                String tok = notifToken(body);
                var stored = collections.notifTokenHash(tenantId, collectionId);
                if (tok == null || stored.isEmpty() || !WebhookSignatures.constantTimeEquals(WebhookSignatures.sha256Hex(tok), stored.get())) return unauthorized();
            }
            // The body decides nothing: amount and status come from the provider's status API for a collection WE created (pending, this tenant).
            var c = collections.onVerifiedCallback(tenantId, collectionId);
            if (!"pending".equals(c.status())) {   // remember only a callback that settled something, so a provider retry after a still-pending answer is processed again
                tx.execute(sys, () -> jdbc.update("insert into revenue_cycle.provider_webhook_event (tenant_id, event_key, provider, received_at) values (?,?,?,?) on conflict do nothing", tenantId, key, c.provider(), java.sql.Timestamp.from(now)));
            }
            return ResponseEntity.ok(Map.of("status", c.status()));
        } catch (RevenueException e) {
            return e.kind() == RevenueException.Kind.NOT_FOUND ? notFound() : problem(HttpStatus.BAD_REQUEST, "callback could not be applied");
        } catch (CollectionService.CollectionUnavailable e) {
            return problem(HttpStatus.SERVICE_UNAVAILABLE, "payment provider unavailable, retry later");   // the provider retries; nothing was recorded
        }
    }

    private static ResponseEntity<ProblemDetail> unauthorized() { return problem(HttpStatus.UNAUTHORIZED, "callback authenticity could not be verified"); }
    private static ResponseEntity<ProblemDetail> notFound() { return problem(HttpStatus.NOT_FOUND, "not found"); }

    private static String notifToken(String body) {
        try { var n = tools.jackson.databind.json.JsonMapper.builder().build().readTree(body).path("notif_token"); return n.isString() ? n.asString() : null; } catch (RuntimeException e) { return null; }
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus s, String detail) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, detail);
        p.setTitle(s.getReasonPhrase());
        return ResponseEntity.status(s).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(p);
    }
}
