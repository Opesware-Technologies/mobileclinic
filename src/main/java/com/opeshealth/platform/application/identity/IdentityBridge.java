package com.opeshealth.platform.application.identity;

import com.opeshealth.platform.domain.TenantContext;

/**
 * Port: bearer token to {@link TenantContext}. One implementation per option of docs/IDENTITY_BRIDGE_DECISION.md, selected by
 * {@code opes.security.mode} and {@code opes.security.identity.*}. Every failure is an {@link IdentityException}; there is no anonymous or default result.
 */
public interface IdentityBridge {
    String provider();

    TenantContext authenticate(String bearerToken);

    /**
     * Authentication for the offline sync push route only (owner decision, D247 amended): where the mapper allows it, a suspended user
     * is still identified so that queued offline work is not lost. Default: no special case.
     */
    default TenantContext authenticateForOfflinePush(String bearerToken) { return authenticate(bearerToken); }

    /** The usual shape: a verifier (crypto) followed by a claim mapper (authority for tenant, facilities, roles). */
    static IdentityBridge of(String provider, TokenVerifier verifier, IdentityClaimMapper mapper) {
        return new IdentityBridge() {
            @Override public String provider() { return provider; }

            @Override public TenantContext authenticate(String bearerToken) { return mapper.map(verifier.verify(bearerToken)); }

            @Override public TenantContext authenticateForOfflinePush(String bearerToken) {
                ExternalIdentity id = verifier.verify(bearerToken);
                return mapper instanceof MembershipClaimMapper m ? m.mapForOfflinePush(id) : mapper.map(id);
            }
        };
    }
}
