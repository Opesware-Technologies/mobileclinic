package com.opeshealth.platform.infrastructure.security.identity;

import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.opeshealth.platform.application.identity.IdentityException;
import com.opeshealth.platform.application.identity.IdentityException.Reason;
import com.opeshealth.platform.application.identity.JwksFetcher;
import com.opeshealth.platform.application.identity.JwksSource;
import java.net.URI;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * JWKS cache in front of the injected {@link JwksFetcher} (threats T8-T10). Refreshes when the set is older than {@code cacheFor} or
 * a kid is unknown, but never more often than {@code minRefresh}; a failed or malformed fetch keeps the last good set, which is served
 * until {@code maxStale}; after that (or before the first good fetch) the source fails CLOSED. Only RSA signature keys of at least
 * 2048 bits are accepted.
 */
public final class CachingJwksSource implements JwksSource {
    public static final int MAX_DOCUMENT_CHARS = 64 * 1024;
    private static final Logger LOG = LoggerFactory.getLogger(CachingJwksSource.class);

    private final JwksFetcher fetcher;
    private final URI uri;
    private final Clock clock;
    private final Duration cacheFor, minRefresh, maxStale;
    private Map<String, RSAPublicKey> keys = Map.of();
    private Instant loadedAt;      // last GOOD load
    private Instant lastAttemptAt; // last attempt, good or bad

    public CachingJwksSource(JwksFetcher fetcher, URI uri, Set<String> allowedHosts, Clock clock, Duration cacheFor, Duration minRefresh, Duration maxStale) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || !allowedHosts.contains(uri.getHost().toLowerCase(java.util.Locale.ROOT))
                || uri.getUserInfo() != null) throw new IllegalStateException("JWKS URI must be https on an allowed host");
        if (minRefresh.compareTo(Duration.ofSeconds(1)) < 0 || cacheFor.compareTo(minRefresh) < 0 || maxStale.compareTo(cacheFor) < 0)
            throw new IllegalStateException("JWKS timings must satisfy 1s <= min-refresh <= cache <= max-stale");
        this.fetcher = fetcher;
        this.uri = uri;
        this.clock = clock;
        this.cacheFor = cacheFor;
        this.minRefresh = minRefresh;
        this.maxStale = maxStale;
    }

    @Override
    public synchronized Optional<RSAPublicKey> key(String kid) {
        Instant now = clock.instant();
        boolean expired = loadedAt == null || !now.isBefore(loadedAt.plus(cacheFor));
        if ((expired || !keys.containsKey(kid)) && (lastAttemptAt == null || !now.isBefore(lastAttemptAt.plus(minRefresh)))) refresh(now);
        if (loadedAt == null || !now.isBefore(loadedAt.plus(maxStale))) throw new IdentityException(Reason.KEYS_UNAVAILABLE);
        return Optional.ofNullable(keys.get(kid));
    }

    private void refresh(Instant now) {
        lastAttemptAt = now;
        try {
            String body = fetcher.fetch(uri);
            if (body == null || body.length() > MAX_DOCUMENT_CHARS) throw new IllegalStateException("JWKS document missing or too large");
            Map<String, RSAPublicKey> fresh = new HashMap<>();
            for (JWK k : JWKSet.parse(body).getKeys()) {
                if (!(k instanceof RSAKey rsa) || rsa.getKeyID() == null || rsa.getKeyID().isBlank()) continue;
                if (rsa.getKeyUse() != null && !KeyUse.SIGNATURE.equals(rsa.getKeyUse())) continue;
                RSAPublicKey pub = rsa.toRSAPublicKey();
                if (pub.getModulus().bitLength() < 2048) continue;
                fresh.put(rsa.getKeyID(), pub);
            }
            if (fresh.isEmpty()) throw new IllegalStateException("JWKS document holds no usable RSA signing key");
            keys = Map.copyOf(fresh);
            loadedAt = now;
        } catch (Exception e) {
            // Class name only: the body and the exception text of a hostile endpoint do not belong in logs.
            LOG.warn("JWKS refresh failed ({}); keeping {} cached key(s)", e.getClass().getSimpleName(), keys.size());
        }
    }
}
