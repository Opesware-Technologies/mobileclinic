package com.opeshealth.platform.application;

import com.opeshealth.platform.application.ApiKeyException.Kind;
import com.opeshealth.platform.application.ApiKeyModels.*;
import com.opeshealth.platform.domain.ApiKeyTokens;
import com.opeshealth.platform.domain.ApiProducts;
import com.opeshealth.platform.domain.ApiProducts.Access;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;

/**
 * Tenant-admin management of API clients and keys (admin role, own tenant only; RLS binds every statement). A key's secret exists
 * only in the {@link IssuedKey} returned by {@link #issueKey} / {@link #rotateKey}; only its SHA-256 is persisted. Every
 * lifecycle change writes an audit entry with identifiers only.
 */
public class ApiKeyAdminService {
    public static final String ACTOR_PREFIX = "apikey:";
    private final TenantScopedTransactions tx;
    private final ApiKeyRepository repo;
    private final ApiKeyProperties props;
    private final Clock clock;

    public ApiKeyAdminService(TenantScopedTransactions tx, ApiKeyRepository repo, ApiKeyProperties props, Clock clock) {
        this.tx = tx;
        this.repo = repo;
        this.props = props;
        this.clock = clock;
    }

    private static void requireAdmin(TenantContext ctx) {
        if (!ctx.hasRole("admin") || ctx.actorId().startsWith(ACTOR_PREFIX)) throw new ApiKeyException(Kind.FORBIDDEN, "admin role required");
    }

    private static ApiKeyException invalid(String m) { return new ApiKeyException(Kind.INVALID, m); }

    public Client createClient(TenantContext ctx, String name, Set<String> facilityIds, Integer rateLimitPerMinute) {
        requireAdmin(ctx);
        if (name == null || name.isBlank() || name.length() > 120) throw invalid("name is required (max 120 characters)");
        if (rateLimitPerMinute != null && (rateLimitPerMinute < 1 || rateLimitPerMinute > 100_000)) throw invalid("rateLimitPerMinute out of range");
        Set<String> fac = facilityIds == null ? Set.of() : new LinkedHashSet<>(facilityIds);
        for (String f : fac) {
            if (f == null || f.isBlank() || f.equals(TenantContext.ALL_FACILITIES)) throw invalid("invalid facility id");
            // An admin limited to some sites cannot mint a credential for sites it cannot itself access.
            if (!ctx.canAccessFacility(f)) throw new ApiKeyException(Kind.FORBIDDEN, "facility not accessible to the caller");
        }
        if (fac.isEmpty() && !ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES)) {
            throw new ApiKeyException(Kind.FORBIDDEN, "a whole-tenant client needs a whole-tenant admin; list facilityIds");
        }
        Instant now = clock.instant();
        Client c = new Client(ctx.tenantId(), UUID.randomUUID().toString(), name.trim(), "active", fac, rateLimitPerMinute, ctx.actorId(), now, null);
        try {
            return tx.execute(ctx, () -> {
                repo.insertClient(c);
                repo.audit(ctx.tenantId(), ctx.actorId(), "api_client.created", "api_client", c.clientId(), now);
                return c;
            });
        } catch (DuplicateKeyException e) {
            throw new ApiKeyException(Kind.CONFLICT, "an active client with this name already exists");
        }
    }

    public List<Client> clients(TenantContext ctx, String afterId, int limit) {
        requireAdmin(ctx);
        return tx.execute(ctx, () -> repo.clients(ctx.tenantId(), afterId, limit));
    }

    /** Revokes the client and every key it has; idempotent. */
    public Client revokeClient(TenantContext ctx, String clientId) {
        requireAdmin(ctx);
        Instant now = clock.instant();
        return tx.execute(ctx, () -> {
            Client c = repo.client(ctx.tenantId(), clientId).orElseThrow(() -> new ApiKeyException(Kind.NOT_FOUND, "client not found"));
            if (c.active()) {
                repo.revokeClient(ctx.tenantId(), clientId, ctx.actorId(), now);
                repo.revokeKeysOfClient(ctx.tenantId(), clientId, ctx.actorId(), now);
                repo.audit(ctx.tenantId(), ctx.actorId(), "api_client.revoked", "api_client", clientId, now);
            }
            return repo.client(ctx.tenantId(), clientId).orElseThrow();
        });
    }

    public IssuedKey issueKey(TenantContext ctx, String clientId, Map<String, Access> scopes, Integer ttlDays) {
        requireAdmin(ctx);
        Map<String, Access> checked = checkScopes(scopes);
        Duration ttl = ttl(ttlDays);
        Instant now = clock.instant();
        return inTx(ctx, () -> {
            Client c = repo.client(ctx.tenantId(), clientId).orElseThrow(() -> new ApiKeyException(Kind.NOT_FOUND, "client not found"));
            if (!c.active()) throw new ApiKeyException(Kind.CONFLICT, "client is revoked");
            IssuedKey k = insert(ctx, c, checked, now, ttl);
            repo.audit(ctx.tenantId(), ctx.actorId(), "api_key.issued", "api_key", k.key().row().keyId(), now);
            return k;
        });
    }

    /** Issues a successor with the same scopes; the old key keeps working until min(its expiry, now + overlap), then stops. */
    public IssuedKey rotateKey(TenantContext ctx, String keyId, Integer overlapDays, Integer ttlDays) {
        requireAdmin(ctx);
        int overlap = overlapDays == null ? props.rotationOverlapDays() : overlapDays;
        if (overlap < 0 || overlap > props.maxOverlapDays()) throw invalid("overlapDays must be between 0 and " + props.maxOverlapDays());
        Duration ttl = ttl(ttlDays);
        Instant now = clock.instant();
        return inTx(ctx, () -> {
            KeyRow old = repo.key(ctx.tenantId(), keyId).orElseThrow(() -> new ApiKeyException(Kind.NOT_FOUND, "key not found"));
            if (!"active".equals(old.status(now))) throw new ApiKeyException(Kind.CONFLICT, "only an active key can be rotated");
            if (old.rotatedTo() != null) throw new ApiKeyException(Kind.CONFLICT, "key was already rotated");
            Client c = repo.client(ctx.tenantId(), old.clientId()).orElseThrow();
            if (!c.active()) throw new ApiKeyException(Kind.CONFLICT, "client is revoked");
            IssuedKey fresh = insert(ctx, c, repo.scopes(ctx.tenantId(), keyId), now, ttl);
            Instant end = now.plus(Duration.ofDays(overlap));
            Instant newExpiry = end.isBefore(old.expiresAt()) ? end : old.expiresAt();
            if (!newExpiry.isAfter(old.createdAt())) { // zero overlap at the key's own creation instant: a DB check forbids expiry <= creation, so revoke instead
                repo.revokeKey(ctx.tenantId(), keyId, ctx.actorId(), now);
                newExpiry = old.expiresAt();
            }
            repo.expireKeyAt(ctx.tenantId(), keyId, newExpiry, fresh.key().row().keyId());
            repo.audit(ctx.tenantId(), ctx.actorId(), "api_key.rotated", "api_key", keyId, now);
            return fresh;
        });
    }

    public KeyView revokeKey(TenantContext ctx, String keyId) {
        requireAdmin(ctx);
        Instant now = clock.instant();
        return tx.execute(ctx, () -> {
            KeyRow k = repo.key(ctx.tenantId(), keyId).orElseThrow(() -> new ApiKeyException(Kind.NOT_FOUND, "key not found"));
            if (!k.revoked()) {
                repo.revokeKey(ctx.tenantId(), keyId, ctx.actorId(), now);
                repo.audit(ctx.tenantId(), ctx.actorId(), "api_key.revoked", "api_key", keyId, now);
            }
            return new KeyView(repo.key(ctx.tenantId(), keyId).orElseThrow(), repo.scopes(ctx.tenantId(), keyId));
        });
    }

    public List<KeyView> keys(TenantContext ctx, String clientId, String afterId, int limit) {
        requireAdmin(ctx);
        return tx.execute(ctx, () -> {
            repo.client(ctx.tenantId(), clientId).orElseThrow(() -> new ApiKeyException(Kind.NOT_FOUND, "client not found"));
            return repo.keys(ctx.tenantId(), clientId, afterId, limit).stream()
                    .map(k -> new KeyView(k, repo.scopes(ctx.tenantId(), k.keyId()))).toList();
        });
    }

    /** Daily usage of the caller's own tenant, at most 92 days per request. Defaults to the last 30 days. */
    public UsagePage usage(TenantContext ctx, LocalDate from, LocalDate to, String productId, String keyId, String cursor, int limit) {
        requireAdmin(ctx);
        LocalDate end = to == null ? LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC) : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (start.isAfter(end)) throw invalid("from must not be after to");
        if (start.plusDays(92).isBefore(end)) throw invalid("range is limited to 92 days");
        if (productId != null && !ApiProducts.PRODUCTS.contains(productId)) throw invalid("unknown product");
        return tx.execute(ctx, () -> repo.usage(ctx.tenantId(), start.atStartOfDay().toInstant(ZoneOffset.UTC),
                end.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC), productId, keyId, cursor, limit));
    }

    private <T> T inTx(TenantContext ctx, java.util.function.Supplier<T> work) {
        try {
            return tx.execute(ctx, work);
        } catch (DuplicateKeyException e) {
            throw new ApiKeyException(Kind.CONFLICT, "key prefix collision, retry");
        }
    }

    private IssuedKey insert(TenantContext ctx, Client c, Map<String, Access> scopes, Instant now, Duration ttl) {
        ApiKeyTokens.Generated g = ApiKeyTokens.generate();
        KeyRow row = new KeyRow(ctx.tenantId(), UUID.randomUUID().toString(), c.clientId(), g.prefix(), g.secretHash(), ctx.actorId(), now, now.plus(ttl), null, null);
        repo.insertKey(row, scopes);
        return new IssuedKey(new KeyView(row, scopes), g.token());
    }

    private Map<String, Access> checkScopes(Map<String, Access> scopes) {
        if (scopes == null || scopes.isEmpty()) throw invalid("at least one scope is required");
        Map<String, Access> out = new LinkedHashMap<>();
        for (var e : scopes.entrySet()) {
            if (!ApiProducts.PRODUCTS.contains(e.getKey()) || e.getValue() == null) throw invalid("unknown product or access: " + e.getKey());
            out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    private Duration ttl(Integer days) {
        int d = days == null ? props.defaultTtlDays() : days;
        if (d < 1 || d > props.maxTtlDays()) throw invalid("ttlDays must be between 1 and " + props.maxTtlDays());
        return Duration.ofDays(d);
    }
}
