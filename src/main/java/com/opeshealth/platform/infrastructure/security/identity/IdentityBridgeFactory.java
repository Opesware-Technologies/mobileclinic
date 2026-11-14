package com.opeshealth.platform.infrastructure.security.identity;

import com.opeshealth.platform.application.identity.BackendTokens;
import com.opeshealth.platform.application.identity.IdentityBridge;
import com.opeshealth.platform.application.identity.IdentityDirectory;
import com.opeshealth.platform.application.identity.IdentityPolicy;
import com.opeshealth.platform.application.identity.JwksFetcher;
import com.opeshealth.platform.application.identity.MembershipClaimMapper;
import com.opeshealth.platform.application.identity.TokenVerifier;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Builds the configured adapter. Every misconfiguration is an {@link IllegalStateException} at startup: a claim-source typo, a missing
 * project id, a foreign JWKS host or a weak exchange secret never degrades to a weaker mode (threat M33).
 */
public final class IdentityBridgeFactory {
    /** Hosts a JWKS may be fetched from by the membership bridge. Google's securetoken keys only. */
    public static final Set<String> JWKS_HOSTS = com.opeshealth.platform.infrastructure.security.FirebaseTokens.JWKS_HOSTS;

    private IdentityBridgeFactory() {}

    /** @param firebaseMode true when opes.security.mode=firebase */
    public static void validate(IdentityProperties p, boolean firebaseMode) {
        if (!Set.of(IdentityProperties.TOKEN, IdentityProperties.MEMBERSHIP).contains(p.claimSource()))
            throw new IllegalStateException("opes.security.identity.claim-source must be token or membership (got '" + p.claimSource() + "')");
        if (p.exchangeEnabled() && !firebaseMode)
            throw new IllegalStateException("opes.security.identity.exchange.enabled needs opes.security.mode=firebase (the exchange verifies Firebase ID tokens)");
        if (!Set.of("accept", "refuse").contains(p.suspendedUserOfflineSync()))
            throw new IllegalStateException("opes.security.identity.suspended-user-offline-sync must be accept or refuse (got '" + p.suspendedUserOfflineSync() + "')");
        policy(p); // validates blocked statuses and grantable roles
    }

    public static IdentityPolicy policy(IdentityProperties p) {
        return new IdentityPolicy(set(p.blockedTenantStatuses()), p.platformAdminTenantId(), set(p.grantableRoles()), "accept".equals(p.suspendedUserOfflineSync()));
    }

    public static FirebaseTokenVerifier firebaseVerifier(String projectId, String jwksUri, IdentityProperties p, JwksFetcher fetcher, Clock clock) {
        if (fetcher == null) throw new IllegalStateException("no JWKS fetcher is configured");
        if (jwksUri == null || jwksUri.isBlank()) throw new IllegalStateException("the Firebase JWKS URI is missing");
        CachingJwksSource keys = new CachingJwksSource(fetcher, URI.create(jwksUri.trim()), JWKS_HOSTS, clock, Duration.ofSeconds(p.jwks().cacheSeconds()),
                Duration.ofSeconds(p.jwks().minRefreshSeconds()), Duration.ofSeconds(p.jwks().maxStaleSeconds()));
        return new FirebaseTokenVerifier(projectId, keys, clock, Duration.ofSeconds(p.clockSkewSeconds()));
    }

    public static BackendTokens backendTokens(IdentityProperties p, Clock clock) {
        return new BackendTokenService(p.exchange().signingSecret(), clock, Duration.ofSeconds(p.exchange().ttlSeconds()));
    }

    /** Option A, membership-enforced: the Firebase ID token is the bearer; the membership row decides tenant, facilities and roles. */
    public static IdentityBridge firebaseMembership(TokenVerifier firebaseVerifier, IdentityDirectory directory, IdentityPolicy policy) {
        return IdentityBridge.of("firebase-membership", firebaseVerifier, new MembershipClaimMapper(directory, policy));
    }

    /** Option B: the bearer is the backend token; the membership is still read on every request. */
    public static IdentityBridge exchange(BackendTokens tokens, IdentityDirectory directory, IdentityPolicy policy) {
        return IdentityBridge.of("exchange", tokens, new MembershipClaimMapper(directory, policy));
    }

    private static Set<String> set(List<String> l) { return l == null ? null : new LinkedHashSet<>(l); }
}
