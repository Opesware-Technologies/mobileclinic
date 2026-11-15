package com.opeshealth.platform.application.identity;

import com.opeshealth.platform.application.identity.BackendTokens.Issued;

/**
 * Option B: swaps a verified upstream (Firebase) ID token for a short-lived backend token. The upstream token is verified exactly as
 * in option A and the membership must be active at exchange time; the backend token carries tenant and membership version so that
 * every later request can be re-checked against the table.
 */
public final class TokenExchangeService {
    private final TokenVerifier upstream;
    private final MembershipClaimMapper memberships;
    private final BackendTokens tokens;

    public TokenExchangeService(TokenVerifier upstream, MembershipClaimMapper memberships, BackendTokens tokens) {
        this.upstream = upstream;
        this.memberships = memberships;
        this.tokens = tokens;
    }

    public Issued exchange(String upstreamToken) {
        ExternalIdentity id = upstream.verify(upstreamToken);
        return tokens.issue(id, memberships.resolveForExchange(id));
    }
}
