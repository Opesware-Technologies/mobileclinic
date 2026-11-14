package com.opeshealth.platform.infrastructure.security.identity;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code opes.security.identity.*}: which identity bridge runs when {@code opes.security.mode=keycloak} (docs/IDENTITY_BRIDGE_DECISION.md).
 * provider: keycloak (default: the existing resource-server path, unchanged) | firebase (option A) | exchange (option B).
 * claim-source (provider keycloak only): token (default: tenant_id claim) | membership (the server-side table decides, option C hardened).
 * Nothing here is a secret except exchange.signing-secret, which has no default and arrives only through the environment.
 */
@ConfigurationProperties("opes.security.identity")
public record IdentityProperties(String provider, String claimSource, Integer clockSkewSeconds, List<String> blockedTenantStatuses, String platformAdminTenantId,
        List<String> grantableRoles, Firebase firebase, Jwks jwks, Exchange exchange) {
    public static final String KEYCLOAK = "keycloak", FIREBASE = "firebase", EXCHANGE = "exchange";
    public static final String DEFAULT_JWKS_URI = "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

    public record Firebase(String projectId, String jwksUri) {
        public Firebase { jwksUri = jwksUri == null || jwksUri.isBlank() ? DEFAULT_JWKS_URI : jwksUri.trim(); }
    }

    public record Jwks(Integer cacheSeconds, Integer minRefreshSeconds, Integer maxStaleSeconds) {
        public Jwks {
            cacheSeconds = cacheSeconds == null ? 3600 : cacheSeconds;
            minRefreshSeconds = minRefreshSeconds == null ? 60 : minRefreshSeconds;
            maxStaleSeconds = maxStaleSeconds == null ? 86400 : maxStaleSeconds;
        }
    }

    public record Exchange(String signingSecret, Integer ttlSeconds) {
        public Exchange { ttlSeconds = ttlSeconds == null ? 300 : ttlSeconds; }
    }

    public IdentityProperties {
        provider = provider == null || provider.isBlank() ? KEYCLOAK : provider.trim();
        claimSource = claimSource == null || claimSource.isBlank() ? "token" : claimSource.trim();
        clockSkewSeconds = clockSkewSeconds == null ? 60 : clockSkewSeconds;
        firebase = firebase == null ? new Firebase(null, null) : firebase;
        jwks = jwks == null ? new Jwks(null, null, null) : jwks;
        exchange = exchange == null ? new Exchange(null, null) : exchange;
    }

    public static IdentityProperties defaults() { return new IdentityProperties(null, null, null, null, null, null, null, null, null); }

    public boolean membershipClaims() { return "membership".equals(claimSource); }
}
