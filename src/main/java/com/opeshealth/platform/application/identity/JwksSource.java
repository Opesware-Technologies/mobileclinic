package com.opeshealth.platform.application.identity;

import java.security.interfaces.RSAPublicKey;
import java.util.Optional;

/**
 * Port: the signing keys of the pinned identity provider, by key id. Empty = no such key (the token is rejected).
 * Throws {@link IdentityException} (KEYS_UNAVAILABLE) when no trustworthy key set is available: callers fail closed.
 */
public interface JwksSource {
    Optional<RSAPublicKey> key(String kid);
}
