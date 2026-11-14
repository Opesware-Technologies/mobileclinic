package com.opeshealth.platform.application.identity;

import com.opeshealth.platform.domain.TenantContext;

/**
 * Port: bearer token to {@link TenantContext}. One implementation per option of docs/IDENTITY_BRIDGE_DECISION.md, selected by
 * {@code opes.security.mode} and {@code opes.security.identity.*}. Every failure is an {@link IdentityException}; there is no anonymous or default result.
 */
public interface IdentityBridge {
    String provider();

    TenantContext authenticate(String bearerToken);

    /** The usual shape: a verifier (crypto) followed by a claim mapper (authority for tenant, facilities, roles). */
    static IdentityBridge of(String provider, TokenVerifier verifier, IdentityClaimMapper mapper) {
        return new IdentityBridge() {
            @Override public String provider() { return provider; }

            @Override public TenantContext authenticate(String bearerToken) { return mapper.map(verifier.verify(bearerToken)); }
        };
    }
}
