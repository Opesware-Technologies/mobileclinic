package com.opeshealth.platform.infrastructure.messaging;

import com.opeshealth.platform.application.WebhookPorts.TransportException;
import com.opeshealth.platform.application.WebhookPorts.WebhookHttpClient;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * Real outbound adapter on the JDK HttpClient: no redirects are followed (a 3xx is a failed delivery, so a receiver cannot bounce us to an internal
 * address), response bodies are discarded, errors are reduced to a short class-level message. The target is validated by the dispatcher right
 * before this call. NOTE (owner input): DNS answers can still change between that check and the connection; production egress must also be
 * restricted at the network layer (egress proxy / VPC rules). Never constructed by tests.
 */
public class JdkWebhookHttpClient implements WebhookHttpClient {
    private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(5)).build();

    @Override
    public Response post(URI url, Map<String, String> headers, String body, Duration timeout) {
        HttpRequest.Builder b = HttpRequest.newBuilder(url).timeout(timeout).POST(HttpRequest.BodyPublishers.ofString(body));
        headers.forEach(b::header);
        try {
            return new Response(client.send(b.build(), HttpResponse.BodyHandlers.discarding()).statusCode());
        } catch (IOException e) {
            throw new TransportException("connection failed: " + e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TransportException("interrupted");
        }
    }
}
