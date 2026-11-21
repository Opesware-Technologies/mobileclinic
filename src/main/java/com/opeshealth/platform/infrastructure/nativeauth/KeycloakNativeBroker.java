package com.opeshealth.platform.infrastructure.nativeauth;

import com.opeshealth.platform.application.nativeauth.Identifier;
import com.opeshealth.platform.application.nativeauth.IdentityProviderPort;
import com.opeshealth.platform.application.nativeauth.NativeAuthException;
import com.opeshealth.platform.application.nativeauth.StaffIdResolver;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keycloak adapter of the native sign-in broker. Two CONFIDENTIAL clients, secrets from the environment only:
 * <ul>
 *   <li>{@code medicabria-native-broker} (OPES_NATIVE_BROKER_SECRET): direct grant (server-side only; client flow override opes-native-direct-grant =
 *   username, password, OTP for every non-patient and for every user with an OTP credential; bound to this client ONLY through
 *   authenticationFlowBindingOverrides.direct_grant, the realm direct-grant flow is unchanged), service account with realm-management view-users /
 *   query-users (identifier lookup) and NOTHING else: no impersonation, no token exchange, no saas_admin / admin scope mapping, so the secret alone
 *   cannot mint a token for anyone; default scope opes-tenant (audience opes-api, tenant claims).</li>
 *   <li>{@code medicabria-native-verify} (OPES_NATIVE_VERIFY_SECRET): direct grant with flow opes-native-password-check (username + password only), no
 *   scopes, no roles, no audience; used ONLY to check a password before asking a Keycloak OTP; its session is logged out at once.</li>
 * </ul>
 * Lookups: email (exact), phone ({@code q=phoneNumber:<E.164>}), staff ID ({@link StaffIdResolver} when present, else {@code q=staffId:<ID>}).
 * Nothing secret is logged.
 */
public class KeycloakNativeBroker implements IdentityProviderPort {
    private static final Logger LOG = LoggerFactory.getLogger(KeycloakNativeBroker.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record Settings(String baseUrl, String realm, String brokerClientId, String brokerSecret, String verifyClientId, String verifySecret, String scope, Duration timeout) {
        public Settings {
            if (baseUrl == null || baseUrl.isBlank()) throw new IllegalStateException("opes.native-auth.keycloak.base-url is required");
            if (brokerSecret == null || brokerSecret.isBlank()) throw new IllegalStateException("OPES_NATIVE_BROKER_SECRET is required when native sign-in is enabled");
            if (verifySecret == null || verifySecret.isBlank()) throw new IllegalStateException("OPES_NATIVE_VERIFY_SECRET is required when native sign-in is enabled");
            baseUrl = baseUrl.replaceAll("/+$", "");
        }
        String tokenUrl() { return baseUrl + "/realms/" + realm + "/protocol/openid-connect/token"; }
        String logoutUrl() { return baseUrl + "/realms/" + realm + "/protocol/openid-connect/logout"; }
        String admin() { return baseUrl + "/admin/realms/" + realm; }
    }

    private final Settings s;
    private final HttpClient http;
    private final Clock clock;
    private final StaffIdResolver staffIds;
    private volatile String adminToken;
    private volatile Instant adminTokenExpires = Instant.EPOCH;

    public KeycloakNativeBroker(Settings s, HttpClient http, Clock clock, StaffIdResolver staffIds) {
        this.s = s;
        this.http = http;
        this.clock = clock;
        this.staffIds = staffIds;
    }

    // ------------------------------------------------------------------------------------------------------------------ lookups

    @Override
    public Optional<IdpUser> find(Identifier id) { return find(id, null); }

    @Override
    public Optional<IdpUser> find(Identifier id, String tenantHint) {
        String query = switch (id.type()) {
            case EMAIL -> "email=" + enc(id.value()) + "&exact=true";
            case PHONE -> "q=" + enc("phoneNumber:" + id.value()) + "&exact=true";
            case STAFF_ID -> {
                if (staffIds != null) {
                    Optional<String> sub = staffIds.subjectFor(tenantHint, id.value());   // empty without the clinic code: never guessed across tenants
                    if (sub.isEmpty()) yield null;
                    yield "subject:" + sub.get();
                }
                yield "q=" + enc("staffId:" + id.value()) + "&exact=true";
            }
        };
        if (query == null) return Optional.empty();
        if (query.startsWith("subject:")) return bySubject(query.substring(8));
        JsonNode arr = admin("GET", "/users?briefRepresentation=false&max=3&" + query);
        if (arr == null || !arr.isArray()) return Optional.empty();
        List<JsonNode> enabled = new ArrayList<>();
        for (JsonNode u : arr) if (u.path("enabled").asBoolean(false)) enabled.add(u);
        if (enabled.size() != 1) return Optional.empty();   // unknown or ambiguous
        JsonNode u = enabled.get(0);
        if (id.type() == Identifier.Type.EMAIL && !id.value().equalsIgnoreCase(u.path("email").asString(""))) return Optional.empty();
        return Optional.of(user(u));
    }

    @Override
    public Optional<IdpUser> bySubject(String subject) {
        if (subject == null || !subject.matches("[A-Za-z0-9-]{1,64}")) return Optional.empty();
        JsonNode u = admin("GET", "/users/" + subject);
        if (u == null || !u.path("enabled").asBoolean(false)) return Optional.empty();
        return Optional.of(user(u));
    }

    private IdpUser user(JsonNode u) {
        String id = u.path("id").asString();
        JsonNode t = u.path("attributes").path("tenant_id");
        String tenant = t.isArray() && !t.isEmpty() ? t.get(0).asString() : null;
        boolean otp = false;
        JsonNode creds = admin("GET", "/users/" + id + "/credentials");
        if (creds != null && creds.isArray()) for (JsonNode c : creds) if ("otp".equals(c.path("type").asString())) otp = true;
        return new IdpUser(id, u.path("username").asString(), tenant, otp);
    }

    // ------------------------------------------------------------------------------------------------------------------ grants

    @Override
    public Outcome verifyPassword(String username, char[] password) {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("grant_type", "password");
        f.put("client_id", s.verifyClientId());
        f.put("client_secret", s.verifySecret());
        f.put("username", username);
        Grant g = token(f, password);
        if (g.outcome() == Outcome.OK && g.tokens().refreshToken() != null) logout(s.verifyClientId(), s.verifySecret(), g.tokens().refreshToken());
        return g.outcome();
    }

    @Override
    public Grant passwordGrant(String username, char[] password, String totp) {
        Map<String, String> f = broker("password");
        f.put("username", username);
        if (totp != null) f.put("totp", totp);
        return token(f, password);
    }

    @Override
    public void decoyLookup() {
        try { admin("GET", "/users/" + java.util.UUID.randomUUID() + "/credentials"); } catch (NativeAuthException e) { /* timing only */ }
    }

    @Override
    public Grant refresh(String refreshToken) {
        // only refresh tokens of THIS client's sessions are sent with its secret (Keycloak checks it too); offline tokens are never refreshed here
        JsonNode rt = claims(refreshToken);
        if (rt == null || !s.brokerClientId().equals(rt.path("azp").asString("")) || !"Refresh".equals(rt.path("typ").asString(""))) return Grant.INVALID;
        Map<String, String> f = broker("refresh_token");
        f.put("refresh_token", refreshToken);
        return token(f, null);
    }

    @Override
    public void logout(String refreshToken) { logout(s.brokerClientId(), s.brokerSecret(), refreshToken); }

    private void logout(String clientId, String secret, String refreshToken) {
        try {
            send(HttpRequest.newBuilder(URI.create(s.logoutUrl())).timeout(s.timeout()).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form(Map.of("client_id", clientId, "client_secret", secret, "refresh_token", refreshToken), null))).build());
        } catch (RuntimeException e) {
            LOG.warn("native-auth logout call failed ({})", e.getClass().getSimpleName());
        }
    }

    /** Payload of a JWT-shaped token (no signature check: only used to refuse foreign tokens before calling Keycloak, which verifies them). */
    private static JsonNode claims(String jwt) {
        try {
            String[] p = jwt.split("\\.");
            return p.length == 3 ? JSON.readTree(java.util.Base64.getUrlDecoder().decode(p[1])) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private Map<String, String> broker(String grant) {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("grant_type", grant);
        f.put("client_id", s.brokerClientId());
        f.put("client_secret", s.brokerSecret());
        if (s.scope() != null && !s.scope().isBlank() && !"refresh_token".equals(grant)) f.put("scope", s.scope());
        return f;
    }

    private Grant token(Map<String, String> fields, char[] password) {
        HttpResponse<String> r;
        try {
            r = send(HttpRequest.newBuilder(URI.create(s.tokenUrl())).timeout(s.timeout()).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form(fields, password))).build());
        } catch (NativeAuthException e) {
            return Grant.UNAVAILABLE;
        }
        if (r.statusCode() >= 500) return Grant.UNAVAILABLE;
        if (r.statusCode() != 200) return Grant.INVALID;
        JsonNode j = JSON.readTree(r.body());
        String at = j.path("access_token").asString(null);
        if (at == null) return Grant.INVALID;
        return Grant.ok(new TokenSet(at, j.path("refresh_token").asString(null), j.path("id_token").asString(null), j.path("expires_in").asLong(0), j.path("refresh_expires_in").asLong(0)));
    }

    // ------------------------------------------------------------------------------------------------------------------ admin

    private JsonNode admin(String method, String path) {
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create(s.admin() + path)).timeout(s.timeout()).header("Authorization", "Bearer " + adminToken())
                .header("Accept", "application/json").method(method, HttpRequest.BodyPublishers.noBody()).build());
        if (r.statusCode() == 404) return null;
        if (r.statusCode() == 401) adminTokenExpires = Instant.EPOCH;
        if (r.statusCode() != 200) throw new NativeAuthException(503, "unavailable", "Sign-in is temporarily unavailable. Try again shortly.", 30);
        return JSON.readTree(r.body());
    }

    private String adminToken() {
        if (adminToken != null && clock.instant().isBefore(adminTokenExpires)) return adminToken;
        synchronized (this) {
            if (adminToken != null && clock.instant().isBefore(adminTokenExpires)) return adminToken;
            Map<String, String> f = new LinkedHashMap<>();
            f.put("grant_type", "client_credentials");
            f.put("client_id", s.brokerClientId());
            f.put("client_secret", s.brokerSecret());
            Grant g = token(f, null);
            if (g.outcome() != Outcome.OK) throw new NativeAuthException(503, "unavailable", "Sign-in is temporarily unavailable. Try again shortly.", 30);
            adminToken = g.tokens().accessToken();
            adminTokenExpires = clock.instant().plusSeconds(Math.max(10, g.tokens().expiresIn() - 30));
            return adminToken;
        }
    }

    private HttpResponse<String> send(HttpRequest req) {
        try {
            return http.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            LOG.warn("native-auth identity provider unreachable ({})", e.getClass().getSimpleName());
            throw new NativeAuthException(503, "unavailable", "Sign-in is temporarily unavailable. Try again shortly.", 30);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new NativeAuthException(503, "unavailable", "Sign-in is temporarily unavailable. Try again shortly.", 30);
        }
    }

    private static String enc(String v) { return URLEncoder.encode(v, StandardCharsets.UTF_8); }

    /** Form body (the password is only ever in this transient request body, never logged). */
    private static String form(Map<String, String> fields, char[] password) {
        StringJoiner j = new StringJoiner("&");
        fields.forEach((k, v) -> j.add(enc(k) + "=" + enc(v)));
        if (password != null) j.add("password=" + enc(new String(password)));
        return j.toString();
    }
}
