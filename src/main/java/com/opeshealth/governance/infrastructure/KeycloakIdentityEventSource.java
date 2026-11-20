package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.IdentityEventSource;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keycloak admin API adapter of {@link IdentityEventSource} (same config pattern as the native sign-in broker: base URL + realm + a confidential
 * service-account client whose secret comes from the environment only, OPES_AUDIT_KEYCLOAK_SECRET). The client needs realm-management {@code view-events}
 * and nothing else. Reads GET /admin/realms/{realm}/events (LOGIN_ERROR, REFRESH_TOKEN_ERROR) and /admin-events (USER UPDATE). Nothing secret is logged.
 */
public class KeycloakIdentityEventSource implements IdentityEventSource {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record Settings(String baseUrl, String realm, String clientId, String clientSecret, Duration timeout) {
        public Settings {
            if (baseUrl == null || baseUrl.isBlank()) throw new IllegalStateException("opes.audit.keycloak-import.base-url is required when the import is enabled");
            if (realm == null || !realm.matches("[A-Za-z0-9_-]{1,64}")) throw new IllegalStateException("opes.audit.keycloak-import.realm is required");
            if (clientSecret == null || clientSecret.isBlank()) throw new IllegalStateException("OPES_AUDIT_KEYCLOAK_SECRET is required when the import is enabled");
            baseUrl = baseUrl.replaceAll("/+$", "");
            if (timeout == null) timeout = Duration.ofSeconds(10);
        }
        String tokenUrl() { return baseUrl + "/realms/" + realm + "/protocol/openid-connect/token"; }
        String admin() { return baseUrl + "/admin/realms/" + realm; }
    }

    private final Settings s;
    private final HttpClient http;
    private final Clock clock;
    private volatile String token;
    private volatile Instant tokenExpires = Instant.EPOCH;

    public KeycloakIdentityEventSource(Settings s, HttpClient http, Clock clock) { this.s = s; this.http = http; this.clock = clock; }

    @Override
    public List<LoginEvent> loginEvents(Instant from, int max) {
        JsonNode arr = get("/events?type=LOGIN_ERROR&type=REFRESH_TOKEN_ERROR&dateFrom=" + day(from) + "&first=0&max=" + max);
        List<LoginEvent> out = new ArrayList<>();
        if (arr != null && arr.isArray()) for (JsonNode e : arr) {
            Instant t = Instant.ofEpochMilli(e.path("time").asLong(0));
            if (t.isBefore(from)) continue;
            Map<String, String> d = new LinkedHashMap<>();
            JsonNode det = e.path("details");
            if (det.isObject()) for (String k : det.propertyNames()) if ("reason".equals(k)) d.put(k, det.get(k).asString(""));
            out.add(new LoginEvent(text(e, "id"), t, text(e, "type"), text(e, "userId"), text(e, "sessionId"), text(e, "clientId"), text(e, "error"), d));
        }
        out.sort(Comparator.comparing(LoginEvent::time));
        return out;
    }

    @Override
    public List<AdminEvent> adminEvents(Instant from, int max) {
        JsonNode arr = get("/admin-events?resourceTypes=USER&operationTypes=UPDATE&dateFrom=" + day(from) + "&first=0&max=" + max);
        List<AdminEvent> out = new ArrayList<>();
        if (arr != null && arr.isArray()) for (JsonNode e : arr) {
            Instant t = Instant.ofEpochMilli(e.path("time").asLong(0));
            if (t.isBefore(from)) continue;
            out.add(new AdminEvent(text(e, "id"), t, text(e, "operationType"), text(e, "resourceType"), text(e, "resourcePath"), text(e, "representation")));
        }
        out.sort(Comparator.comparing(AdminEvent::time));
        return out;
    }

    private static String day(Instant i) { return i.atZone(ZoneOffset.UTC).toLocalDate().toString(); }
    private static String text(JsonNode n, String f) { JsonNode v = n.get(f); return v == null || v.isNull() ? null : v.asString(); }

    private JsonNode get(String path) {
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create(s.admin() + path)).timeout(s.timeout()).header("Authorization", "Bearer " + token())
                .header("Accept", "application/json").GET().build());
        if (r.statusCode() == 401) tokenExpires = Instant.EPOCH;
        if (r.statusCode() / 100 != 2) throw new IllegalStateException("identity provider event read failed: HTTP " + r.statusCode());
        return JSON.readTree(r.body());
    }

    private synchronized String token() {
        if (token != null && clock.instant().isBefore(tokenExpires)) return token;
        String form = "grant_type=client_credentials&client_id=" + enc(s.clientId()) + "&client_secret=" + enc(s.clientSecret());
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create(s.tokenUrl())).timeout(s.timeout()).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build());
        if (r.statusCode() != 200) throw new IllegalStateException("identity provider token request failed: HTTP " + r.statusCode());
        JsonNode t = JSON.readTree(r.body());
        token = t.path("access_token").asString();
        tokenExpires = clock.instant().plusSeconds(Math.max(10, t.path("expires_in").asLong(60) - 30));
        return token;
    }

    private HttpResponse<String> send(HttpRequest req) {
        try {
            return http.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException("identity provider unreachable");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted");
        }
    }

    private static String enc(String v) { return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8); }
}
