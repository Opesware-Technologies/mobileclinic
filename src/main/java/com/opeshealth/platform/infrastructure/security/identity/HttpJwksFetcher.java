package com.opeshealth.platform.infrastructure.security.identity;

import com.opeshealth.platform.application.identity.JwksFetcher;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * The production JWKS fetcher: one HTTPS GET, no redirects, short timeouts, no credentials. The URI was validated (https, allowed
 * host) by {@link CachingJwksSource}. Never used in tests (they inject a fake), so the build makes no network call.
 */
public final class HttpJwksFetcher implements JwksFetcher {
    private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(5)).build();

    @Override
    public String fetch(URI uri) throws Exception {
        if (!"https".equalsIgnoreCase(uri.getScheme())) throw new IllegalArgumentException("https only");
        HttpResponse<String> r = client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).header("Accept", "application/json").GET().build(),
                HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new IllegalStateException("JWKS endpoint answered " + r.statusCode());
        return r.body();
    }
}
