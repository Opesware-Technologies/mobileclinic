package com.opeshealth.platform.application.identity;

import com.opeshealth.platform.application.identity.IdentityDirectory.Membership;
import java.time.Instant;

/** Port (option B): mints the short-lived backend token handed out by the token exchange. Verification is a {@link TokenVerifier}. */
public interface BackendTokens extends TokenVerifier {
    record Issued(String token, Instant expiresAt, long expiresInSeconds) {}

    Issued issue(ExternalIdentity identity, Membership membership);
}
