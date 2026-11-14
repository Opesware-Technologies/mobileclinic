package com.opeshealth.platform.infrastructure.hardening;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code opes.cors.*}. allowed-origins is an EXACT-origin allow-list; empty (the default) means same-origin only. allow-credentials defaults to false
 * (the API uses bearer tokens, not cookies); a wildcard origin is refused at startup whatever this says.
 */
@ConfigurationProperties("opes.cors")
public record CorsProperties(List<String> allowedOrigins, List<String> allowedMethods, List<String> allowedHeaders, List<String> exposedHeaders,
        boolean allowCredentials, Long maxAgeSeconds) {
    public CorsProperties {
        allowedOrigins = allowedOrigins == null ? List.of() : allowedOrigins.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
        allowedMethods = allowedMethods == null || allowedMethods.isEmpty() ? List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS") : allowedMethods;
        allowedHeaders = allowedHeaders == null || allowedHeaders.isEmpty()
                ? List.of("Authorization", "Content-Type", "Accept", "Idempotency-Key", "If-Match", "X-Correlation-Id") : allowedHeaders;
        exposedHeaders = exposedHeaders == null || exposedHeaders.isEmpty() ? List.of("X-Correlation-Id", "Retry-After", "ETag", "Location") : exposedHeaders;
        maxAgeSeconds = maxAgeSeconds == null ? 3600L : maxAgeSeconds;
    }
}
