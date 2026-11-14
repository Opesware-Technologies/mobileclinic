package com.opeshealth.platform.application;

import com.opeshealth.platform.application.ApiKeyModels.*;
import com.opeshealth.platform.domain.ApiKeyTokens;
import com.opeshealth.platform.domain.ApiProducts;
import com.opeshealth.platform.domain.ApiProducts.Access;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.domain.TokenBucketRateLimiter;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The API-key request path: authenticate, enforce scope, rate limit, meter. It is separate from, and never consulted by, the
 * bearer/Keycloak path. Order: (1) key found by prefix, constant-time hash compare, not revoked, not expired; (2) tenant-bound:
 * client active and the tenant's {@code api.keys} flag ON; (3) product scope for the path and method; (4) per-key then per-tenant
 * rate limit. Every refusal to an unauthenticated caller is the same generic 401 (no oracle for unknown/revoked/expired).
 * Nothing here logs or stores a key; usage events hold identifiers, method, status and outcome only.
 */
public class ApiKeyGateway {
    public static final String FLAG = "api.keys";
    private static final Logger LOG = LoggerFactory.getLogger(ApiKeyGateway.class);

    public enum Status { ALLOWED, UNAUTHENTICATED, FORBIDDEN, RATE_LIMITED }

    public record Decision(Status status, AuthenticatedKey key, String product, long retryAfterSeconds, TenantContext context) {
        static Decision denied(Status s) { return new Decision(s, null, null, 0, null); }
    }

    private final ApiKeyRepository repo;
    private final TenantScopedTransactions tx;
    private final TenantFeatureFlags flags;
    private final ApiKeyProperties props;
    private final TokenBucketRateLimiter limiter;
    private final Clock clock;

    public ApiKeyGateway(ApiKeyRepository repo, TenantScopedTransactions tx, TenantFeatureFlags flags, ApiKeyProperties props, TokenBucketRateLimiter limiter, Clock clock) {
        this.repo = repo;
        this.tx = tx;
        this.flags = flags;
        this.props = props;
        this.limiter = limiter;
        this.clock = clock;
    }

    /** Authentication only (steps 1 and 2). */
    public Optional<AuthenticatedKey> authenticate(String presentedKey) {
        var parsed = ApiKeyTokens.parse(presentedKey);
        if (parsed.isEmpty()) {
            ApiKeyTokens.matches("x", null); // equalise work with a well-formed unknown key
            return Optional.empty();
        }
        Optional<KeyRow> row = repo.findKeyByPrefix(parsed.get().prefix());
        boolean hashOk = ApiKeyTokens.matches(parsed.get().secret(), row.map(KeyRow::secretHash).orElse(null));
        Instant now = clock.instant();
        if (row.isEmpty() || !hashOk || row.get().revoked() || row.get().expired(now)) return Optional.empty();
        KeyRow k = row.get();
        TenantContext probe = new TenantContext(k.tenantId(), Set.of(TenantContext.ALL_FACILITIES), ApiKeyAdminService.ACTOR_PREFIX + k.keyId(), Set.of(), false);
        return tx.execute(probe, () -> {
            Optional<Client> c = repo.client(k.tenantId(), k.clientId());
            if (c.isEmpty() || !c.get().active() || !flags.isEnabled(probe, FLAG)) return Optional.<AuthenticatedKey>empty();
            Set<String> fac = c.get().facilityIds().isEmpty() ? Set.of(TenantContext.ALL_FACILITIES) : c.get().facilityIds();
            return Optional.of(new AuthenticatedKey(k.tenantId(), k.keyId(), k.clientId(), fac, repo.scopes(k.tenantId(), k.keyId()), c.get().rateLimitPerMinute()));
        });
    }

    /** Full decision for one request. A denial after authentication is metered here; an allowed request is metered by {@link #completed}. */
    public Decision admit(String presentedKey, String method, String path) {
        Optional<AuthenticatedKey> auth;
        try {
            auth = authenticate(presentedKey);
        } catch (RuntimeException e) {
            LOG.warn("api key authentication failed internally: {}", e.getClass().getSimpleName()); // never the key
            return Decision.denied(Status.UNAUTHENTICATED);
        }
        if (auth.isEmpty()) return Decision.denied(Status.UNAUTHENTICATED);
        AuthenticatedKey k = auth.get();
        Optional<String> product = ApiProducts.productFor(path);
        Access needed = ApiProducts.accessFor(method);
        if (product.isEmpty() || k.scopes().get(product.get()) == null || !k.scopes().get(product.get()).allows(needed)) {
            record(k, product.orElse(null), method, 403, "forbidden");
            return new Decision(Status.FORBIDDEN, k, product.orElse(null), 0, null);
        }
        int perKey = k.clientRateLimit() != null ? k.clientRateLimit() : props.perKeyPerMinute();
        var byKey = limiter.tryAcquire("k:" + k.keyId(), perKey);
        if (!byKey.allowed()) return limited(k, product.get(), method, byKey.retryAfterSeconds());
        var byTenant = limiter.tryAcquire("t:" + k.tenantId(), props.perTenantPerMinute());
        if (!byTenant.allowed()) {
            limiter.refund("k:" + k.keyId());
            return limited(k, product.get(), method, byTenant.retryAfterSeconds());
        }
        // Roles come only from owner configuration (default none), never from the key itself: a scope alone grants no staff role.
        Set<String> roles = props.productRoles().getOrDefault(product.get(), Set.of());
        TenantContext ctx = new TenantContext(k.tenantId(), k.facilityIds(), ApiKeyAdminService.ACTOR_PREFIX + k.keyId(), roles, false);
        return new Decision(Status.ALLOWED, k, product.get(), 0, ctx);
    }

    private Decision limited(AuthenticatedKey k, String product, String method, long retryAfter) {
        record(k, product, method, 429, "rate_limited");
        return new Decision(Status.RATE_LIMITED, k, product, retryAfter, null);
    }

    /** Meters an admitted request once its status is known. Never throws. */
    public void completed(Decision d, String method, int status) {
        if (d.status() != Status.ALLOWED) return;
        record(d.key(), d.product(), method, status, status >= 400 ? "error" : "ok");
    }

    private void record(AuthenticatedKey k, String product, String method, int status, String outcome) {
        try {
            TenantContext c = new TenantContext(k.tenantId(), Set.of(TenantContext.ALL_FACILITIES), ApiKeyAdminService.ACTOR_PREFIX + k.keyId(), Set.of(), false);
            String m = method == null ? "GET" : method.toUpperCase();
            tx.execute(c, () -> {
                repo.insertUsage(new UsageEvent(UUID.randomUUID().toString(), k.tenantId(), k.keyId(), k.clientId(), product, m.length() > 7 ? m.substring(0, 7) : m,
                        Math.max(100, Math.min(599, status)), outcome, clock.instant()));
                return null;
            });
        } catch (RuntimeException e) {
            LOG.warn("api usage event not recorded: {}", e.getClass().getSimpleName());
        }
    }
}
