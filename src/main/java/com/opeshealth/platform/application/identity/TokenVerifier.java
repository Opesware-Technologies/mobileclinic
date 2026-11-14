package com.opeshealth.platform.application.identity;

/** Port: cryptographic verification of a bearer token. Implementations fail closed with {@link IdentityException}. */
public interface TokenVerifier {
    ExternalIdentity verify(String token);
}
