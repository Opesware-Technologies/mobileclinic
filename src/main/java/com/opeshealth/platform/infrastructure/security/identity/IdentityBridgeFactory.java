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
 * Builds the configured adapter. Every misconfiguration is an {@link IllegalStateException} at startup: an unknown provider, a
 * claim-source typo, a missing project id or a weak exchange secret never degrades to a weaker mode (threat T33).
 */
public final class IdentityBridgeFactory {
    /** Hosts a JWKS may be fetched from. Google's securetoken keys only. */
    public static final Set<String> JWKS_HOSTS = Set.of("www.googleapis.com");

    private IdentityBridgeFactory() {}

    public static void validate(IdentityProperties p) {
        if (!Set.of(IdentityProperties.KEYCLOAK, IdentityProperties.FIREBASE, IdentityProperties.EXCHANGE).contains(p.provider()))
            throw new IllegalStateException("opes.security.identity.provider must be keycloak, firebase or exchange (got '" + p.provider() + "')");
        if (!Set.of("token", "membership").contains(p.claimSource()))
            throw new IllegalStateException("opes.security.identity.claim-source must be token or membership (got '" + p.claimSource() + "')");
        policy(p); // validates blocked statuses and grantable roles
    }

    public static IdentityPolicy policy(IdentityProperties p) {
        return new IdentityPolicy(set(p.blockedTenantStatuses()), p.platformAdminTenantId(), set(p.grantableRoles()));
    }

    /** The issuer new memberships are bound to, or null when the deployment has none (provider keycloak without an issuer). */
    public static String membershipIssuer(IdentityProperties p, String keycloakIssuerUri) {
        if (p.provider().equals(IdentityProperties.KEYCLOAK)) return keycloakIssuerUri == null || keycloakIssuerUri.isBlank() ? null : keycloakIssuerUri.trim();
        return p.firebase().projectId() == null || p.firebase().projectId().isBlank() ? null : FirebaseTokenVerifier.ISSUER_PREFIX + p.firebase().projectId().trim();
    }

    public static FirebaseTokenVerifier firebaseVerifier(IdentityProperties p, JwksFetcher fetcher, Clock clock) {
        if (fetcher == null) throw new IllegalStateException("no JWKS fetcher is configured");
        CachingJwksSource keys = new CachingJwksSource(fetcher, URI.create(p.firebase().jwksUri()), JWKS_HOSTS, clock, Duration.ofSeconds(p.jwks().cacheSeconds()),
                Duration.ofSeconds(p.jwks().minRefreshSeconds()), Duration.ofSeconds(p.jwks().maxStaleSeconds()));
        return new FirebaseTokenVerifier(p.firebase().projectId(), keys, clock, Duration.ofSeconds(p.clockSkewSeconds()));
    }

    public static BackendTokens backendTokens(IdentityProperties p, Clock clock) {
        return new BackendTokenService(p.exchange().signingSecret(), clock, Duration.ofSeconds(p.exchange().ttlSeconds()));
    }

    /** Option A. */
    public static IdentityBridge firebase(TokenVerifier firebaseVerifier, IdentityDirectory directory, IdentityPolicy policy) {
        return IdentityBridge.of(IdentityProperties.FIREBASE, firebaseVerifier, new MembershipClaimMapper(directory, policy));
    }

    /** Option B: the bearer is the backend token; the membership is still read on every request. */
    public static IdentityBridge exchange(BackendTokens tokens, IdentityDirectory directory, IdentityPolicy policy) {
        return IdentityBridge.of(IdentityProperties.EXCHANGE, tokens, new MembershipClaimMapper(directory, policy));
    }

    private static Set<String> set(List<String> l) { return l == null ? null : new LinkedHashSet<>(l); }
}
