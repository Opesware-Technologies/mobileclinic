package com.opeshealth.analytics_ai.infrastructure;

import com.opeshealth.analytics_ai.application.AiNotConfiguredException;
import com.opeshealth.analytics_ai.application.AiPorts.AiModelPort;
import com.opeshealth.platform.application.SecretReferences;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import tools.jackson.databind.ObjectMapper;

/**
 * SKELETON for a hosted model provider. Endpoint comes from configuration and the credential from a SECRET REFERENCE (env:NAME or file:/path) resolved at call
 * time; neither is in the repository. It POSTs {"model","prompt"} as JSON over HTTPS with a bearer credential and expects {"text":"..."}; a real provider needs its
 * own request/response mapping, which is an owner decision. Only ever handed SCRUBBED text (the service scrubs first). Fails closed when unconfigured.
 */
public class ProviderAiModelAdapter implements AiModelPort {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final String endpoint, credentialRef;
    private final HttpClient http;

    public ProviderAiModelAdapter(String endpoint, String credentialRef) {
        this.endpoint = endpoint;
        this.credentialRef = credentialRef;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Override
    public String complete(String model, String scrubbedPrompt) {
        if (endpoint == null || endpoint.isBlank()) throw new AiNotConfiguredException("AI provider endpoint is not configured");
        URI uri = URI.create(endpoint.trim());
        boolean local = "localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost());
        if (!"https".equals(uri.getScheme()) && !local) throw new AiNotConfiguredException("AI provider endpoint must be https");
        String key = SecretReferences.resolve(credentialRef).orElseThrow(() -> new AiNotConfiguredException("AI provider credential is not available"));
        try {
            HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).header("Content-Type", "application/json").header("Authorization", "Bearer " + key)
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(Map.of("model", model, "prompt", scrubbedPrompt)))).build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) throw new IllegalStateException("AI provider answered " + res.statusCode());
            String text = JSON.readTree(res.body()).path("text").asString("");
            if (text.isBlank()) throw new IllegalStateException("AI provider returned no text");
            return text;
        } catch (java.io.IOException e) {
            throw new IllegalStateException("AI provider call failed");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("AI provider call interrupted");
        }
    }
}
