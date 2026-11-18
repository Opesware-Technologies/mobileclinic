package com.opeshealth.platform.infrastructure.provider;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/** Small bounded HTTP client shared by the provider adapters. Every call has a connect and a request timeout (the delivery/collection engines call inside a transaction). */
public final class ProviderHttp {
    public record Response(int status, String body) {
        public boolean ok() { return status >= 200 && status < 300; }
        public boolean transientFailure() { return status == 408 || status == 425 || status == 429 || status >= 500; }
    }

    /** The provider could not be reached or timed out: always retryable, carries no payload. */
    public static class Unreachable extends RuntimeException {
        public Unreachable(String what, Throwable cause) { super(what, cause); }
    }

    private final HttpClient client;
    private final Duration timeout;

    public ProviderHttp(Duration connectTimeout, Duration requestTimeout) {
        this.client = HttpClient.newBuilder().connectTimeout(connectTimeout).followRedirects(HttpClient.Redirect.NEVER).build();
        this.timeout = requestTimeout;
    }

    public static ProviderHttp defaults() { return new ProviderHttp(Duration.ofSeconds(5), Duration.ofSeconds(10)); }

    public Response send(String method, String url, Map<String, String> headers, String body) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(timeout);
        headers.forEach(b::header);
        b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        try {
            HttpResponse<String> r = client.send(b.build(), HttpResponse.BodyHandlers.ofString());
            return new Response(r.statusCode(), r.body() == null ? "" : r.body());
        } catch (IOException e) {
            throw new Unreachable("provider unreachable", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Unreachable("interrupted", e);
        }
    }
}
