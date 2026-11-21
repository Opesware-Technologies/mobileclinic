package com.opeshealth.platform.nativeauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.application.nativeauth.Identifier;
import com.opeshealth.platform.application.nativeauth.IdentityProviderPort.Outcome;
import com.opeshealth.platform.application.nativeauth.NativeAuthException;
import com.opeshealth.platform.infrastructure.nativeauth.KeycloakNativeBroker;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The Keycloak adapter against a stub of the realm's token, logout and admin endpoints (a mocked Keycloak; synthetic users only). */
class KeycloakNativeBrokerTest {
    HttpServer server;
    final List<String> requests = new CopyOnWriteArrayList<>();
    final List<Map<String, String>> forms = new CopyOnWriteArrayList<>();
    volatile int tokenStatus = 200;
    KeycloakNativeBroker broker;

    static final String USER = "{\"id\":\"11111111-2222-3333-4444-555555555555\",\"username\":\"pharm1\",\"email\":\"pharm.synthetic@example.test\",\"enabled\":true,"
            + "\"attributes\":{\"tenant_id\":[\"ten_kc1\"],\"staffId\":[\"PHARM-000123\"],\"phoneNumber\":[\"+237690000002\"]}}";

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            String path = ex.getRequestURI().getRawPath() + (ex.getRequestURI().getRawQuery() == null ? "" : "?" + URLDecoder.decode(ex.getRequestURI().getRawQuery(), StandardCharsets.UTF_8));
            requests.add(ex.getRequestMethod() + " " + path + " auth=" + (ex.getRequestHeaders().getFirst("Authorization") != null));
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            int code = 200;
            String out;
            if (path.endsWith("/protocol/openid-connect/token")) {
                Map<String, String> f = new HashMap<>();
                for (String kv : body.split("&")) { String[] p = kv.split("=", 2); f.put(URLDecoder.decode(p[0], StandardCharsets.UTF_8), p.length > 1 ? URLDecoder.decode(p[1], StandardCharsets.UTF_8) : ""); }
                forms.add(f);
                boolean admin = "client_credentials".equals(f.get("grant_type"));
                code = admin ? 200 : tokenStatus;
                out = code == 200 ? "{\"access_token\":\"" + (admin ? "admin-at" : "user-at") + "\",\"refresh_token\":\"rt-1\",\"expires_in\":300,\"refresh_expires_in\":1800}"
                        : "{\"error\":\"invalid_grant\",\"error_description\":\"Invalid user credentials\"}";
            } else if (path.endsWith("/protocol/openid-connect/logout")) {
                code = 204; out = "";
            } else if (path.contains("/users/11111111-2222-3333-4444-555555555555/credentials")) {
                out = "[{\"type\":\"password\"},{\"type\":\"otp\"}]";
            } else if (path.contains("/users/11111111-2222-3333-4444-555555555555")) {
                out = USER;
            } else if (path.contains("/users?") && (path.contains("email=pharm.synthetic@example.test") || path.contains("q=staffId:PHARM-000123") || path.contains("q=phoneNumber:+237690000002"))) {
                out = "[" + USER + "]";
            } else if (path.contains("/users?") && path.contains("email=twins@example.test")) {
                out = "[" + USER + "," + USER.replace("1111", "9999") + "]";
            } else if (path.contains("/users")) {
                out = "[]";
            } else { code = 404; out = ""; }
            byte[] b = out.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(code, code == 204 ? -1 : b.length);
            if (code != 204) ex.getResponseBody().write(b);
            ex.close();
        });
        server.start();
        broker = broker(null);
    }

    KeycloakNativeBroker broker(com.opeshealth.platform.application.nativeauth.StaffIdResolver staff) {
        return new KeycloakNativeBroker(new KeycloakNativeBroker.Settings("http://127.0.0.1:" + server.getAddress().getPort() + "/", "opes", "medicabria-native-broker",
                "broker-secret-synthetic", "medicabria-native-verify", "verify-secret-synthetic", "openid", Duration.ofSeconds(2)), HttpClient.newHttpClient(), Clock.systemUTC(), staff);
    }

    static String jwt(String payload) {
        java.util.Base64.Encoder e = java.util.Base64.getUrlEncoder().withoutPadding();
        return e.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8)) + "." + e.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + ".sig";
    }

    static final String RT = jwt("{\"typ\":\"Refresh\",\"azp\":\"medicabria-native-broker\",\"sub\":\"11111111-2222-3333-4444-555555555555\",\"sid\":\"sid-1\"}");

    @AfterEach
    void stop() { server.stop(0); }

    @Test
    void resolvesEmailPhoneAndStaffIdThroughTheAdminApiWithTheServiceAccount() {
        var u = broker.find(new Identifier(Identifier.Type.EMAIL, "pharm.synthetic@example.test")).orElseThrow();
        assertThat(u.subject()).isEqualTo("11111111-2222-3333-4444-555555555555");
        assertThat(u.username()).isEqualTo("pharm1");
        assertThat(u.tenantId()).isEqualTo("ten_kc1");
        assertThat(u.otpConfigured()).isTrue();
        assertThat(broker.find(new Identifier(Identifier.Type.PHONE, "+237690000002"))).isPresent();
        assertThat(broker.find(new Identifier(Identifier.Type.STAFF_ID, "PHARM-000123"))).isPresent();
        assertThat(broker.find(new Identifier(Identifier.Type.EMAIL, "nobody@example.test"))).isEmpty();
        assertThat(broker.find(new Identifier(Identifier.Type.EMAIL, "twins@example.test"))).as("ambiguous => no account").isEmpty();
        assertThat(requests).anyMatch(r -> r.contains("/admin/realms/opes/users?") && r.contains("q=staffId:PHARM-000123") && r.endsWith("auth=true"));
        assertThat(forms.get(0)).containsEntry("grant_type", "client_credentials").containsEntry("client_id", "medicabria-native-broker");
        assertThat(forms.stream().filter(f -> "client_credentials".equals(f.get("grant_type"))).count()).as("admin token cached").isEqualTo(1);
        // the staff-ID port (workforce StaffIdDirectory adapter) takes precedence over the attribute search
        var viaPort = broker((String t, String id) -> "ten_kc1".equals(t) && "PHARM-000123".equals(id) ? Optional.of("11111111-2222-3333-4444-555555555555") : Optional.empty());
        assertThat(viaPort.find(new Identifier(Identifier.Type.STAFF_ID, "PHARM-000123"), "ten_kc1")).isPresent();
        assertThat(viaPort.find(new Identifier(Identifier.Type.STAFF_ID, "PHARM-000123"), "ten_other")).as("staff IDs are unique per tenant only").isEmpty();
        assertThat(viaPort.find(new Identifier(Identifier.Type.STAFF_ID, "PHARM-000123"))).as("no clinic code: never guessed").isEmpty();
        assertThat(viaPort.find(new Identifier(Identifier.Type.STAFF_ID, "PHARM-000999"), "ten_kc1")).isEmpty();
    }

    @Test
    void grantsUseTheConfidentialClientsAndMapErrors() {
        var g = broker.passwordGrant("pharm1", "Synthetic-pass".toCharArray(), "123456");
        assertThat(g.outcome()).isEqualTo(Outcome.OK);
        assertThat(g.tokens().accessToken()).isEqualTo("user-at");
        assertThat(forms.getLast()).containsEntry("grant_type", "password").containsEntry("client_secret", "broker-secret-synthetic").containsEntry("totp", "123456")
                .containsEntry("password", "Synthetic-pass").containsEntry("scope", "openid");
        assertThat(broker.verifyPassword("pharm1", "Synthetic-pass".toCharArray())).isEqualTo(Outcome.OK);
        assertThat(forms.getLast()).containsEntry("client_id", "medicabria-native-verify").doesNotContainKey("totp");
        assertThat(requests.getLast()).as("the password-check session is ended at once").contains("/logout");
        // no impersonation / token exchange exists on the port any more (blocker of the PR #342 review): the broker secret alone cannot mint a token
        assertThat(java.util.Arrays.stream(com.opeshealth.platform.application.nativeauth.IdentityProviderPort.class.getMethods()).map(java.lang.reflect.Method::getName))
                .doesNotContain("impersonate");
        assertThat(forms).noneMatch(f -> String.valueOf(f.get("grant_type")).contains("token-exchange") || f.containsKey("requested_subject"));
        int before = forms.size();
        assertThat(broker.refresh(RT).outcome()).isEqualTo(Outcome.OK);
        assertThat(forms.getLast()).containsEntry("grant_type", "refresh_token").doesNotContainKey("scope");
        // refresh tokens of another client, offline tokens and non-JWT strings never reach Keycloak with the broker secret
        assertThat(broker.refresh(jwt("{\"typ\":\"Refresh\",\"azp\":\"medicabria-mobile\",\"sub\":\"s\",\"sid\":\"x\"}")).outcome()).isEqualTo(Outcome.INVALID);
        assertThat(broker.refresh(jwt("{\"typ\":\"Offline\",\"azp\":\"medicabria-native-broker\",\"sub\":\"s\",\"sid\":\"x\"}")).outcome()).isEqualTo(Outcome.INVALID);
        assertThat(broker.refresh("rt-1").outcome()).isEqualTo(Outcome.INVALID);
        assertThat(forms).hasSize(before + 1);
        tokenStatus = 401;
        assertThat(broker.passwordGrant("pharm1", "bad".toCharArray(), null).outcome()).isEqualTo(Outcome.INVALID);
        assertThat(broker.verifyPassword("pharm1", "bad".toCharArray())).isEqualTo(Outcome.INVALID);
        tokenStatus = 503;
        assertThat(broker.passwordGrant("pharm1", "x".toCharArray(), null).outcome()).isEqualTo(Outcome.UNAVAILABLE);
        server.stop(0);
        assertThat(broker.refresh(RT).outcome()).isEqualTo(Outcome.UNAVAILABLE);
        assertThatThrownBy(() -> broker(null).find(new Identifier(Identifier.Type.EMAIL, "a@b.cd"))).isInstanceOf(NativeAuthException.class);
    }

    @Test
    void secretsAreRequired() {
        assertThatThrownBy(() -> new KeycloakNativeBroker.Settings("http://kc", "opes", "b", "", "v", "s", "openid", Duration.ofSeconds(1))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new KeycloakNativeBroker.Settings("http://kc", "opes", "b", "s", "v", " ", "openid", Duration.ofSeconds(1))).isInstanceOf(IllegalStateException.class);
    }
}
