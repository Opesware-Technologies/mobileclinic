package com.opeshealth.platform.infrastructure.security.identity;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code opes.security.identity.*}: opt-in hardening of the identity bridge on top of {@code opes.security.mode} (docs/IDENTITY_BRIDGE_DECISION.md).
 * claim-source: token (default: tenant, facilities and roles from signed claims, exactly as before: Keycloak claims, or Firebase custom
 *               claims of D231) | membership (the server-side user_memberships row is read on EVERY request and decides).
 * suspended-user-offline-sync: accept (default, owner decision of 2026-11-14: the queued offline work of a suspended user is still accepted at
 *               the sync push route, with a warning) | refuse (a suspended user is refused everywhere).
 * exchange.enabled (firebase mode only, option B): the API bearer is a short-lived backend token obtained at the token-exchange route.
 * Nothing here is a secret except exchange.signing-secret, which has no default and arrives only through the environment.
 * The Firebase project id and JWKS URI stay in SecurityProperties (opes.security.firebase-project-id / firebase-jwks-uri, D230).
 */
@ConfigurationProperties("opes.security.identity")
public record IdentityProperties(String claimSource, Integer clockSkewSeconds, List<String> blockedTenantStatuses, String platformAdminTenantId,
        List<String> grantableRoles, Jwks jwks, Exchange exchange, String suspendedUserOfflineSync) {
    public static final String TOKEN = "token", MEMBERSHIP = "membership";

    public record Jwks(Integer cacheSeconds, Integer minRefreshSeconds, Integer maxStaleSeconds) {
        public Jwks {
            cacheSeconds = cacheSeconds == null ? 3600 : cacheSeconds;
            minRefreshSeconds = minRefreshSeconds == null ? 60 : minRefreshSeconds;
            maxStaleSeconds = maxStaleSeconds == null ? 86400 : maxStaleSeconds;
        }
    }

    public record Exchange(Boolean enabled, String signingSecret, Integer ttlSeconds) {
        public Exchange {
            enabled = enabled != null && enabled;
            ttlSeconds = ttlSeconds == null ? 300 : ttlSeconds;
        }
    }

    public IdentityProperties {
        claimSource = claimSource == null || claimSource.isBlank() ? TOKEN : claimSource.trim();
        clockSkewSeconds = clockSkewSeconds == null ? 60 : clockSkewSeconds;
        jwks = jwks == null ? new Jwks(null, null, null) : jwks;
        exchange = exchange == null ? new Exchange(null, null, null) : exchange;
        suspendedUserOfflineSync = suspendedUserOfflineSync == null || suspendedUserOfflineSync.isBlank() ? "accept" : suspendedUserOfflineSync.trim();
    }

    public static IdentityProperties defaults() { return new IdentityProperties(null, null, null, null, null, null, null, null); }

    public boolean membershipClaims() { return MEMBERSHIP.equals(claimSource); }

    public boolean exchangeEnabled() { return exchange.enabled(); }
}
