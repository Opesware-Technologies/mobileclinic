package com.opeshealth.platform.application.identity;

import java.net.URI;

/** Port: fetches the raw JWKS document. The only network call of the bridge; tests inject a fake, production an HTTPS client. */
public interface JwksFetcher {
    /** @return the response body; throws any exception on failure (the caller keeps its last good keys). */
    String fetch(URI uri) throws Exception;
}
