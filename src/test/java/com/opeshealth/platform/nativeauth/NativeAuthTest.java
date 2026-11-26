package com.opeshealth.platform.nativeauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.api.FormRegisterProblemAdvice;
import com.opeshealth.platform.api.NativeAuthAccountController;
import com.opeshealth.platform.api.NativeAuthController;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.nativeauth.AttemptGuard;
import com.opeshealth.platform.application.nativeauth.Identifier;
import com.opeshealth.platform.application.nativeauth.IdentityProviderPort;
import com.opeshealth.platform.application.nativeauth.NativeAuthService;
import com.opeshealth.platform.application.nativeauth.NativeAuthSettings;
import com.opeshealth.platform.application.nativeauth.PasskeyService;
import com.opeshealth.platform.application.nativeauth.NativeCredentialStore;
import com.opeshealth.platform.application.nativeauth.SecretBox;
import com.opeshealth.platform.application.nativeauth.Totp;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.nativeauth.JdbcNativeCredentialStore;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.webauthn4j.data.AttestationConveyancePreference;
import com.webauthn4j.data.AuthenticatorAssertionResponse;
import com.webauthn4j.data.AuthenticatorAttestationResponse;
import com.webauthn4j.data.AuthenticatorSelectionCriteria;
import com.webauthn4j.data.PublicKeyCredential;
import com.webauthn4j.data.PublicKeyCredentialCreationOptions;
import com.webauthn4j.data.PublicKeyCredentialParameters;
import com.webauthn4j.data.PublicKeyCredentialRequestOptions;
import com.webauthn4j.data.PublicKeyCredentialRpEntity;
import com.webauthn4j.data.PublicKeyCredentialType;
import com.webauthn4j.data.PublicKeyCredentialUserEntity;
import com.webauthn4j.data.ResidentKeyRequirement;
import com.webauthn4j.data.UserVerificationRequirement;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.test.authenticator.webauthn.PackedAuthenticator;
import com.webauthn4j.test.authenticator.webauthn.WebAuthnAuthenticatorAdaptor;
import com.webauthn4j.test.client.ClientPlatform;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Native in-app sign-in broker over HTTP (MockMvc) with real PostgreSQL as the NOBYPASSRLS app role and a stub identity provider standing in for the
 * Keycloak token/admin endpoints (the Keycloak HTTP adapter itself is covered by KeycloakNativeBrokerTest against a stub HTTP server): identifier
 * resolution (email, phone, staff ID), anti-enumeration, wrong password, Keycloak OTP and app TOTP (enrolment, replay), PKCE-bound one-time codes,
 * replayed and expired flows, rate limit and lockout, passkey registration + sign-in with a webauthn4j emulated authenticator (origin, counter,
 * revocation) and tenant isolation. Synthetic data only.
 */
class NativeAuthTest {
    static final String RP = "medicabria.test";
    static final String ORIGIN = "https://" + RP;
    static final JsonMapper JSON = JsonMapper.builder().build();
    static EmbeddedPostgres pg;
    static JdbcTemplate app, owner;
    static RlsTenantScopedTransactions tx;
    static JdbcNativeCredentialStore store;
    static JdbcTenantFeatureFlags flags;

    final List<String> audit = new CopyOnWriteArrayList<>();
    final List<Long> sleeps = new CopyOnWriteArrayList<>();
    final MutableClock clock = new MutableClock();
    StubIdp idp;
    NativeAuthService auth;
    PasskeyService passkeys;
    MockMvc mvc;

    static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-20T10:00:00Z");
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId z) { return this; }
        @Override public Instant instant() { return now; }
        void plus(Duration d) { now = now.plus(d); }
    }

    /** Stand-in for Keycloak: synthetic users, passwords, optional Keycloak OTP secret; tokens are unsigned JWT-shaped strings with the claims the broker reads. */
    static final class StubIdp implements IdentityProviderPort {
        record U(String subject, String username, String tenant, String email, String phone, String staffId, String password, Set<String> roles, byte[] kcOtp) {}
        final Map<String, U> users = new HashMap<>();
        final List<String> calls = new CopyOnWriteArrayList<>();
        final Clock clock;
        StubIdp(Clock clock) { this.clock = clock; }
        void add(U u) { users.put(u.subject(), u); }
        private IdpUser idp(U u) { return new IdpUser(u.subject(), u.username(), u.tenant(), u.kcOtp() != null); }
        @Override public Optional<IdpUser> find(Identifier id) {
            calls.add("find:" + id.type());
            return users.values().stream().filter(u -> switch (id.type()) {
                case EMAIL -> id.value().equals(u.email());
                case PHONE -> id.value().equals(u.phone());
                case STAFF_ID -> id.value().equals(u.staffId());
            }).findFirst().map(this::idp);
        }
        @Override public Optional<IdpUser> bySubject(String s) { return Optional.ofNullable(users.get(s)).map(this::idp); }
        private U byName(String n) { return users.values().stream().filter(u -> u.username().equals(n)).findFirst().orElse(null); }
        @Override public Outcome verifyPassword(String username, char[] pw) {
            calls.add("verify");
            U u = byName(username);
            return u != null && u.password().equals(new String(pw)) ? Outcome.OK : Outcome.INVALID;
        }
        /**
         * The broker client's flow opes-native-direct-grant: OTP REQUIRED for every user without the patient role and for patients who have one.
         * {@code staffOtpInFlow = false} models a realm where that binding was lost (the broker must still refuse staff without a Keycloak OTP);
         * {@code adminScopeMapped = true} models a realm that still scope-maps saas_admin / admin to the broker (the broker must still refuse).
         */
        volatile boolean staffOtpInFlow = true, adminScopeMapped = false;
        volatile String rotatedSid = null;
        @Override public Grant passwordGrant(String username, char[] pw, String totp) {
            calls.add("password" + (totp == null ? "" : "+totp"));
            U u = byName(username);
            if (u == null || !u.password().equals(new String(pw))) return Grant.INVALID;
            boolean otpRequired = u.kcOtp() != null || (staffOtpInFlow && !u.roles().contains("patient"));
            if (otpRequired && (u.kcOtp() == null || totp == null || Totp.verify(u.kcOtp(), totp, clock.instant().getEpochSecond(), 0) < 0)) return Grant.INVALID;
            return Grant.ok(tokens(u, "sid-" + u.subject()));
        }
        @Override public Grant refresh(String rt) {
            calls.add("refresh");
            Map<?, ?> c = payload(rt);
            if (c == null || !"medicabria-native-broker".equals(c.get("azp"))) return Grant.INVALID;
            U u = users.get(String.valueOf(c.get("sub")));
            return u == null ? Grant.INVALID : Grant.ok(tokens(u, rotatedSid != null ? rotatedSid : String.valueOf(c.get("sid"))));
        }
        @Override public void logout(String rt) { calls.add("logout"); }
        TokenSet tokens(U u, String sid) {
            java.util.Set<String> roles = new java.util.TreeSet<>(u.roles());
            if (!adminScopeMapped) roles.removeAll(Set.of("saas_admin", "admin"));
            String payload = "{\"sub\":\"" + u.subject() + "\",\"sid\":\"" + sid + "\",\"tenant_id\":\"" + u.tenant() + "\",\"realm_access\":{\"roles\":["
                    + String.join(",", roles.stream().map(r -> "\"" + r + "\"").toList()) + "]}}";
            return new TokenSet(jwt(payload), jwt("{\"typ\":\"Refresh\",\"azp\":\"medicabria-native-broker\",\"sub\":\"" + u.subject() + "\",\"sid\":\"" + sid + "\"}"), null, 300, 1800);
        }
        static String jwt(String payload) {
            Base64.Encoder e = Base64.getUrlEncoder().withoutPadding();
            return e.encodeToString("{\"alg\":\"none\"}".getBytes()) + "." + e.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + ".sig";
        }
        static Map<?, ?> payload(String jwt) {
            try { return JSON.readValue(Base64.getUrlDecoder().decode(jwt.split("\\.")[1]), Map.class); } catch (RuntimeException e) { return null; }
        }
    }

    static final byte[] KC_OTP = Totp.newSecret();

    @BeforeAll
    static void startDb() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(NativeAuthTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE na_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_na1','N1'),('ten_na2','N2')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_na1','api.mobile_practitioner',true),('ten_na2','api.mobile_practitioner',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("na_login", "postgres"), "na_login", "x");
        app = new JdbcTemplate(ds);
        DataSourceTransactionManager tm = new DataSourceTransactionManager(ds);
        tx = new RlsTenantScopedTransactions(tm, app);
        store = new JdbcNativeCredentialStore(app, tm);
        flags = new JdbcTenantFeatureFlags(tx, app);
    }

    @AfterAll
    static void stopDb() throws Exception { pg.close(); }

    @BeforeEach
    void setUp() {
        owner.update("delete from platform.native_passkey");
        owner.update("delete from platform.native_totp");
        owner.update("delete from platform.native_auth_failure");
        idp = new StubIdp(clock);
        idp.add(new StubIdp.U("sub-pat-1", "pat1", "ten_na1", "awa.synthetic@example.test", "+237670000001", null, "Pat-pass-1", Set.of("patient", "offline_access", "default-roles-opes"), null));
        idp.add(new StubIdp.U("sub-sa-1", "saas1", "ten_na1", "saas.synthetic@example.test", null, "ADM-000001", "Sa-pass-1", Set.of("saas_admin", "clinician"), KC_OTP));
        idp.add(new StubIdp.U("sub-adm-1", "adm1", "ten_na1", "admin.synthetic@example.test", null, null, "Adm-pass-1", Set.of("admin"), null));
        idp.add(new StubIdp.U("sub-ph-1", "pharm1", "ten_na1", "pharm.synthetic@example.test", "+237690000002", "PHARM-000123", "Ph-pass-1", Set.of("pharmacist"), null));
        idp.add(new StubIdp.U("sub-doc-1", "doc1", "ten_na1", "doc.synthetic@example.test", null, "DOC-000777", "Doc-pass-1", Set.of("clinician"), KC_OTP));
        idp.add(new StubIdp.U("sub-nurse-2", "nurse2", "ten_na2", "nurse.synthetic@example.test", null, "NURS-000001", "Nurse-pass-2", Set.of("triage_nurse"), null));
        build(new AttemptGuard.Limits(1000, 1000, 5, 900, 100, 4000));
    }

    void build(AttemptGuard.Limits limits) {
        AttemptGuard.Sleeper sleeper = sleeps::add;
        AuditRecorder rec = (ctx, f, action, id, details) -> audit.add(ctx.tenantId() + "|" + action + "|" + ctx.actorId() + "|" + details);
        NativeAuthSettings s = new NativeAuthSettings(Duration.ofMinutes(5), Duration.ofSeconds(60), 5, 0, 0, "237", true, "Medicabria", RP, "Medicabria", Set.of(ORIGIN), 10);
        auth = new NativeAuthService(idp, store, tx, rec, new AttemptGuard(limits, clock, sleeper), SecretBox.random(), s, clock, sleeper);
        passkeys = new PasskeyService(auth, idp, store, tx, rec, clock);
        mvc = MockMvcBuilders.standaloneSetup(new NativeAuthController(auth, passkeys, 0), new NativeAuthAccountController(auth, passkeys, flags))
                .setControllerAdvice(new FormRegisterProblemAdvice()).build();
    }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    // ------------------------------------------------------------------------------------------------------------------ helpers

    static final String VERIFIER = "synthetic-verifier-0123456789-abcdefghijklmnopqrstuvwxyz";
    static final String CHALLENGE = NativeAuthService.s256(VERIFIER);

    MockHttpServletResponse call(String path, String body) throws Exception {
        return mvc.perform(post(NativeAuthController.BASE + path).contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse();
    }

    JsonNode ok(String path, String body) throws Exception {
        MockHttpServletResponse r = call(path, body);
        assertThat(r.getStatus()).as(path + " " + r.getContentAsString()).isEqualTo(200);
        assertThat(r.getHeader("Cache-Control")).contains("no-store");
        return JSON.readTree(r.getContentAsString());
    }

    String start(String identifier) throws Exception {
        return ok("/start", "{\"identifier\":\"" + identifier + "\",\"codeChallenge\":\"" + CHALLENGE + "\",\"codeChallengeMethod\":\"S256\"}").get("flowId").asString();
    }

    JsonNode password(String flow, String pw) throws Exception { return ok("/password", "{\"flowId\":\"" + flow + "\",\"password\":\"" + pw + "\"}"); }

    JsonNode tokens(String code) throws Exception { return ok("/token", "{\"code\":\"" + code + "\",\"codeVerifier\":\"" + VERIFIER + "\"}"); }

    static String sub(String jwt) { return String.valueOf(StubIdp.payload(jwt).get("sub")); }

    static String problemCode(MockHttpServletResponse r) throws Exception { return JSON.readTree(r.getContentAsString()).get("code").asString(); }

    String now(byte[] secret) { return Totp.code(secret, Totp.step(clock.instant().getEpochSecond())); }

    static TenantContext ctx(String tenant, String subject, String role) { return new TenantContext(tenant, Set.of("*"), subject, Set.of(role), true); }

    // ------------------------------------------------------------------------------------------------------------------ tests

    @Test
    void identifiersAreNormalised() {
        assertThat(Identifier.e164("6 70 00 00 01", "237")).isEqualTo("+237670000001");
        assertThat(Identifier.e164("237670000001", "237")).isEqualTo("+237670000001");
        assertThat(Identifier.e164("00237 670000001", "237")).isEqualTo("+237670000001");
        assertThat(Identifier.e164("+33 6 12 34 56 78", "237")).isEqualTo("+33612345678");
        assertThat(Identifier.e164("12", "237")).isNull();
        assertThat(Identifier.candidates("  Awa.Synthetic@Example.TEST ", "237")).containsExactly(new Identifier(Identifier.Type.EMAIL, "awa.synthetic@example.test"));
        assertThat(Identifier.candidates("pharm000123", "237")).containsExactly(new Identifier(Identifier.Type.STAFF_ID, "PHARM-000123"));
        assertThat(Identifier.candidates("Pharm-000123", "237")).containsExactly(new Identifier(Identifier.Type.STAFF_ID, "PHARM-000123"));
        assertThat(Identifier.candidates("670000001", "237")).extracting(Identifier::type).containsExactly(Identifier.Type.PHONE, Identifier.Type.STAFF_ID);
        assertThat(Identifier.candidates("not an id!", "237")).isEmpty();
    }

    @Test
    void emailPhoneAndStaffIdSignInWithPkceBoundOneTimeCode() throws Exception {
        // patient by email: no second factor required -> code -> tokens
        JsonNode s = password(start("Awa.Synthetic@example.test"), "Pat-pass-1");
        assertThat(s.get("next").asString()).isEqualTo("code");
        JsonNode t = tokens(s.get("code").asString());
        assertThat(sub(t.get("refreshToken").asString())).isEqualTo("sub-pat-1");
        assertThat(t.get("tokenType").asString()).isEqualTo("Bearer");
        // patient by national phone format
        assertThat(password(start("6 70 00 00 01"), "Pat-pass-1").get("next").asString()).isEqualTo("code");
        // staff by staff ID without the dash, any case: no Keycloak OTP -> refused, never offered an enrolment with the password alone
        MockHttpServletResponse e = call("/password", "{\"flowId\":\"" + start("pharm000123") + "\",\"password\":\"Ph-pass-1\"}");
        assertThat(e.getStatus()).isEqualTo(403);
        assertThat(problemCode(e)).isEqualTo("second_factor_required");
        assertThat(e.getContentAsString()).doesNotContain("otpauth").doesNotContain("enrollment");
        assertThat(audit).anyMatch(a -> a.startsWith("ten_na1|LOGIN|sub-pat-1|Native in-app sign-in succeeded (password)"));
        assertThat(String.join("\n", audit)).doesNotContain("Pat-pass-1").doesNotContain("eyJ");
    }

    @Test
    void unknownAccountsAreIndistinguishable() throws Exception {
        JsonNode known = ok("/start", "{\"identifier\":\"awa.synthetic@example.test\",\"codeChallenge\":\"" + CHALLENGE + "\",\"codeChallengeMethod\":\"S256\"}");
        JsonNode unknown = ok("/start", "{\"identifier\":\"nobody.synthetic@example.test\",\"codeChallenge\":\"" + CHALLENGE + "\",\"codeChallengeMethod\":\"S256\"}");
        assertThat(fieldNames(known)).isEqualTo(fieldNames(unknown));
        assertThat(known.get("methods")).isEqualTo(unknown.get("methods"));
        assertThat(known.get("expiresIn")).isEqualTo(unknown.get("expiresIn"));
        MockHttpServletResponse wrong = call("/password", "{\"flowId\":\"" + known.get("flowId").asString() + "\",\"password\":\"nope\"}");
        MockHttpServletResponse none = call("/password", "{\"flowId\":\"" + unknown.get("flowId").asString() + "\",\"password\":\"nope\"}");
        assertThat(wrong.getStatus()).isEqualTo(401).isEqualTo(none.getStatus());
        assertThat(wrong.getContentAsString()).isEqualTo(none.getContentAsString());
        assertThat(problemCode(wrong)).isEqualTo("invalid_credentials");
        assertThat(wrong.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        // garbage identifiers still get a flow (no validation oracle)
        assertThat(start("!!")).isNotBlank();
        // the Keycloak-OTP account also answers 401 for a wrong password (checked first by the password-only client), never "otp"
        MockHttpServletResponse doc = call("/password", "{\"flowId\":\"" + start("DOC-000777") + "\",\"password\":\"nope\"}");
        assertThat(doc.getContentAsString()).isEqualTo(none.getContentAsString());
        assertThat(audit).anyMatch(a -> a.contains("|LOGIN|sub-pat-1|Native in-app sign-in failed: invalid password"));
    }

    static List<String> fieldNames(JsonNode n) { List<String> l = new ArrayList<>(); n.propertyNames().forEach(l::add); return l; }

    @Test
    void keycloakOtpRequiredInvalidAndValid() throws Exception {
        String flow = start("doc.synthetic@example.test");
        JsonNode s = password(flow, "Doc-pass-1");
        assertThat(s.get("next").asString()).isEqualTo("otp");
        assertThat(idp.calls).contains("verify").doesNotContain("password");
        MockHttpServletResponse bad = call("/otp", "{\"flowId\":\"" + flow + "\",\"code\":\"000000\"}");
        if (now(KC_OTP).equals("000000")) return;   // 1 in a million
        assertThat(bad.getStatus()).isEqualTo(401);
        assertThat(problemCode(bad)).isEqualTo("invalid_otp");
        JsonNode ok = ok("/otp", "{\"flowId\":\"" + flow + "\",\"code\":\"" + now(KC_OTP) + "\"}");
        assertThat(ok.get("next").asString()).isEqualTo("code");
        assertThat(idp.calls).contains("password+totp");
        assertThat(tokens(ok.get("code").asString()).get("accessToken").asString()).isNotBlank();
        // the finished flow cannot be replayed
        assertThat(problemCode(call("/otp", "{\"flowId\":\"" + flow + "\",\"code\":\"" + now(KC_OTP) + "\"}"))).isEqualTo("flow_invalid");
        assertThat(problemCode(call("/password", "{\"flowId\":\"" + flow + "\",\"password\":\"Doc-pass-1\"}"))).isEqualTo("flow_invalid");
    }

    /** Blocker of the PR #342 review: the broker never releases a token for a staff user whose OTP Keycloak did not verify, even if the realm lets it through. */
    @Test
    void brokerCannotMintATokenForStaffWithoutKeycloakOtp() throws Exception {
        idp.staffOtpInFlow = false;   // mis-configured realm: the broker flow lost its staff OTP step
        String flow = start("PHARM-000123");
        MockHttpServletResponse r = call("/password", "{\"flowId\":\"" + flow + "\",\"password\":\"Ph-pass-1\"}");
        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(problemCode(r)).isEqualTo("second_factor_required");
        assertThat(idp.calls).contains("password", "logout");   // the session Keycloak opened is ended at once
        assertThat(audit).anyMatch(a -> a.startsWith("ten_na1|LOGIN|sub-ph-1|Native in-app sign-in refused: staff account without a verified second factor"));
        assertThat(problemCode(call("/otp", "{\"flowId\":\"" + flow + "\",\"code\":\"123456\"}"))).isEqualTo("flow_invalid");
        // an authenticator enrolled from the app (password-only holder) does not count for staff either
        tx.execute(ctx("ten_na1", "sub-ph-1", "pharmacist"), () -> store.insertTotp(new NativeCredentialStore.TotpSecret("ten_na1", "sub-ph-1",
                SecretBox.random().seal(Totp.newSecret(), null), 0), clock.instant()));
        assertThat(problemCode(call("/password", "{\"flowId\":\"" + start("+237 690 000 002") + "\",\"password\":\"Ph-pass-1\"}"))).isEqualTo("second_factor_required");
        // with the realm configured as documented, Keycloak itself refuses the grant (no OTP credential): told to set up 2FA, still no token
        idp.staffOtpInFlow = true;
        assertThat(problemCode(call("/password", "{\"flowId\":\"" + start("NURS-000001") + "\",\"password\":\"Nurse-pass-2\"}"))).isEqualTo("second_factor_required");
        assertThat(problemCode(call("/password", "{\"flowId\":\"" + start("NURS-000001") + "\",\"password\":\"wrong\"}"))).isEqualTo("invalid_credentials");
        assertThat(idp.calls).noneMatch(c -> c.contains("impersonate") || c.contains("exchange"));
    }

    /** Blocker: saas_admin / admin are never issued to the app, even after a correct password + Keycloak OTP and even if the realm still scope-maps them. */
    @Test
    void brokerCannotMintATokenForAdminOrSaasAdmin() throws Exception {
        idp.adminScopeMapped = true;
        String flow = start("saas.synthetic@example.test");
        assertThat(password(flow, "Sa-pass-1").get("next").asString()).isEqualTo("otp");
        MockHttpServletResponse r = call("/otp", "{\"flowId\":\"" + flow + "\",\"code\":\"" + now(KC_OTP) + "\"}");
        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(problemCode(r)).isEqualTo("not_permitted");
        assertThat(idp.calls).contains("password+totp", "logout");
        assertThat(r.getContentAsString()).doesNotContain("\"next\"");
        idp.staffOtpInFlow = false;
        MockHttpServletResponse adm = call("/password", "{\"flowId\":\"" + start("admin.synthetic@example.test") + "\",\"password\":\"Adm-pass-1\"}");
        assertThat(adm.getStatus()).isEqualTo(403);
        assertThat(problemCode(adm)).isEqualTo("not_permitted");
        assertThat(audit).anyMatch(a -> a.contains("|LOGIN|sub-adm-1|Native in-app sign-in refused: administrator roles are never issued to the app"));
        // as configured (no admin scope mapping) the saas_admin user signs in with OTP and the token has no admin role
        idp.adminScopeMapped = false;
        clock.plus(Duration.ofSeconds(30));
        String flow2 = start("ADM-000001");
        password(flow2, "Sa-pass-1");
        JsonNode t = tokens(ok("/otp", "{\"flowId\":\"" + flow2 + "\",\"code\":\"" + now(KC_OTP) + "\"}").get("code").asString());
        assertThat(String.valueOf(StubIdp.payload(t.get("accessToken").asString()).get("realm_access"))).doesNotContain("saas_admin").doesNotContain("admin,").contains("clinician");
    }

    /** Finding 2: one counter per resolved account whatever the spelling, kept in Postgres (survives a restart = a new guard). */
    @Test
    void lockoutIsPerAccountAcrossSpellingsAndSurvivesRestart() throws Exception {
        for (String spelling : List.of("6 70 00 00 01", "+237670000001", "00237670000001", "AWA.synthetic@example.test")) {
            assertThat(call("/password", "{\"flowId\":\"" + start(spelling) + "\",\"password\":\"wrong\"}").getStatus()).isEqualTo(401);
        }
        assertThat(owner.queryForObject("select failure_count from platform.native_auth_failure where tenant_id = 'ten_na1' and subject_id = 'sub-pat-1'", Integer.class)).isEqualTo(4);
        build(new AttemptGuard.Limits(1000, 1000, 5, 900, 0, 0));   // restart: nothing in memory
        assertThat(call("/password", "{\"flowId\":\"" + start("237 670 000 001") + "\",\"password\":\"wrong\"}").getStatus()).isEqualTo(401);
        assertThat(problemCode(call("/password", "{\"flowId\":\"" + start("awa.synthetic@example.test") + "\",\"password\":\"Pat-pass-1\"}"))).isEqualTo("locked");
        clock.plus(Duration.ofMinutes(16));
        assertThat(password(start("670000001"), "Pat-pass-1").get("next").asString()).isEqualTo("code");
        assertThat(owner.queryForObject("select count(*) from platform.native_auth_failure", Long.class)).isZero();
        assertThat(app.queryForObject("select count(*) from platform.native_auth_failure", Long.class)).as("forced RLS: nothing without a tenant").isZero();
    }

    /** Finding 7: default realm roles (offline_access, default-roles-opes) do not turn a patient into staff. */
    @Test
    void patientWithDefaultRolesIsPatientOnly() throws Exception {
        idp.staffOtpInFlow = false;
        assertThat(password(start("awa.synthetic@example.test"), "Pat-pass-1").get("next").asString()).isEqualTo("code");
    }

    @Test
    void wrongVerifierReusedCodeAndExpiredFlowAreRefused() throws Exception {
        String code = password(start("awa.synthetic@example.test"), "Pat-pass-1").get("code").asString();
        MockHttpServletResponse r = call("/token", "{\"code\":\"" + code + "\",\"codeVerifier\":\"" + "x".repeat(43) + "\"}");
        assertThat(r.getStatus()).isEqualTo(400);
        assertThat(problemCode(r)).isEqualTo("invalid_grant");
        assertThat(problemCode(call("/token", "{\"code\":\"" + code + "\",\"codeVerifier\":\"" + VERIFIER + "\"}"))).as("consumed by the failed attempt").isEqualTo("invalid_grant");
        String code2 = password(start("awa.synthetic@example.test"), "Pat-pass-1").get("code").asString();
        tokens(code2);
        assertThat(problemCode(call("/token", "{\"code\":\"" + code2 + "\",\"codeVerifier\":\"" + VERIFIER + "\"}"))).as("single use").isEqualTo("invalid_grant");
        String code3 = password(start("awa.synthetic@example.test"), "Pat-pass-1").get("code").asString();
        clock.plus(Duration.ofSeconds(61));
        assertThat(problemCode(call("/token", "{\"code\":\"" + code3 + "\",\"codeVerifier\":\"" + VERIFIER + "\"}"))).as("60 s code").isEqualTo("invalid_grant");
        String flow = start("awa.synthetic@example.test");
        clock.plus(Duration.ofMinutes(5));
        assertThat(problemCode(call("/password", "{\"flowId\":\"" + flow + "\",\"password\":\"Pat-pass-1\"}"))).as("5 min flow").isEqualTo("flow_invalid");
        assertThat(problemCode(call("/start", "{\"identifier\":\"a@b.cd\",\"codeChallenge\":\"short\",\"codeChallengeMethod\":\"S256\"}"))).isEqualTo("invalid_request");
        assertThat(problemCode(call("/start", "{\"identifier\":\"a@b.cd\",\"codeChallenge\":\"" + CHALLENGE + "\",\"codeChallengeMethod\":\"plain\"}"))).isEqualTo("invalid_request");
    }

    @Test
    void refreshRotatesAndLogoutIsAlways204() throws Exception {
        String rt = tokens(password(start("awa.synthetic@example.test"), "Pat-pass-1").get("code").asString()).get("refreshToken").asString();
        JsonNode rotated = ok("/refresh", "{\"refreshToken\":\"" + rt + "\"}");
        assertThat(sub(rotated.get("refreshToken").asString())).isEqualTo("sub-pat-1");
        assertThat(problemCode(call("/refresh", "{\"refreshToken\":\"stale\"}"))).isEqualTo("invalid_grant");
        // offline tokens and tokens without a session are refused before Keycloak is called
        int calls = idp.calls.size();
        assertThat(problemCode(call("/refresh", "{\"refreshToken\":\"" + StubIdp.jwt("{\"typ\":\"Offline\",\"azp\":\"medicabria-native-broker\",\"sub\":\"sub-pat-1\",\"sid\":\"s\"}") + "\"}")))
                .isEqualTo("invalid_grant");
        assertThat(problemCode(call("/refresh", "{\"refreshToken\":\"" + StubIdp.jwt("{\"typ\":\"Refresh\",\"azp\":\"medicabria-native-broker\",\"sub\":\"sub-pat-1\"}") + "\"}")))
                .isEqualTo("invalid_grant");
        assertThat(idp.calls).hasSize(calls);
        // tokens of another session than the presented one are ended and refused
        idp.rotatedSid = "sid-other";
        assertThat(problemCode(call("/refresh", "{\"refreshToken\":\"" + rotated.get("refreshToken").asString() + "\"}"))).isEqualTo("invalid_grant");
        assertThat(idp.calls.getLast()).isEqualTo("logout");
        assertThat(call("/logout", "{\"refreshToken\":\"rt-x\"}").getStatus()).isEqualTo(204);
        assertThat(call("/logout", "{}").getStatus()).isEqualTo(204);
    }

    @Test
    void progressiveDelaysLockoutAndRateLimit() throws Exception {
        for (int i = 0; i < 5; i++) {
            String flow = start("awa.synthetic@example.test");
            assertThat(call("/password", "{\"flowId\":\"" + flow + "\",\"password\":\"wrong\"}").getStatus()).isEqualTo(401);
        }
        assertThat(sleeps).containsExactly(100L, 200L, 400L, 800L, 1600L);
        MockHttpServletResponse locked = call("/password", "{\"flowId\":\"" + start("awa.synthetic@example.test") + "\",\"password\":\"Pat-pass-1\"}");
        assertThat(locked.getStatus()).isEqualTo(429);
        assertThat(problemCode(locked)).isEqualTo("locked");
        assertThat(locked.getHeader("Retry-After")).isNotNull();
        clock.plus(Duration.ofMinutes(16));
        assertThat(password(start("awa.synthetic@example.test"), "Pat-pass-1").get("next").asString()).isEqualTo("code");

        build(new AttemptGuard.Limits(3, 1000, 5, 900, 0, 0));
        for (int i = 0; i < 3; i++) start("x" + i + "@example.test");
        MockHttpServletResponse limited = call("/start", "{\"identifier\":\"y@example.test\",\"codeChallenge\":\"" + CHALLENGE + "\",\"codeChallengeMethod\":\"S256\"}");
        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(problemCode(limited)).isEqualTo("rate_limited");
        assertThat(Long.parseLong(limited.getHeader("Retry-After"))).isPositive();
        build(new AttemptGuard.Limits(1000, 2, 5, 900, 0, 0));
        start("awa.synthetic@example.test");
        start("AWA.synthetic@example.test");
        assertThat(call("/start", "{\"identifier\":\"awa.synthetic@example.test\",\"codeChallenge\":\"" + CHALLENGE + "\",\"codeChallengeMethod\":\"S256\"}").getStatus())
                .as("per identifier").isEqualTo(429);
    }

    // ------------------------------------------------------------------------------------------------------------------ passkeys

    static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    static final Base64.Decoder D64 = Base64.getUrlDecoder();

    String register(ClientPlatform device, TenantContext who, String name) throws Exception {
        TenantContextHolder.set(who);
        JsonNode o = JSON.readTree(mvc.perform(post(NativeAuthController.BASE + "/passkeys/register/options")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        JsonNode pk = o.get("publicKey");
        assertThat(pk.at("/rp/id").asString()).isEqualTo(RP);
        assertThat(pk.at("/authenticatorSelection/userVerification").asString()).isEqualTo("required");
        PublicKeyCredentialCreationOptions opts = new PublicKeyCredentialCreationOptions(new PublicKeyCredentialRpEntity(RP, "Medicabria"),
                new PublicKeyCredentialUserEntity(D64.decode(pk.at("/user/id").asString()), pk.at("/user/name").asString(), pk.at("/user/displayName").asString()),
                new DefaultChallenge(D64.decode(pk.get("challenge").asString())),
                List.of(new PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.ES256)), 300_000L, List.of(),
                new AuthenticatorSelectionCriteria(null, true, ResidentKeyRequirement.REQUIRED, UserVerificationRequirement.REQUIRED), AttestationConveyancePreference.NONE, null);
        PublicKeyCredential<AuthenticatorAttestationResponse, ?> cred = device.create(opts);
        String body = "{\"registrationId\":\"" + o.get("registrationId").asString() + "\",\"name\":\"" + name + "\",\"credential\":{\"id\":\"" + B64.encodeToString(cred.getRawId())
                + "\",\"type\":\"public-key\",\"response\":{\"clientDataJSON\":\"" + B64.encodeToString(cred.getResponse().getClientDataJSON()) + "\",\"attestationObject\":\""
                + B64.encodeToString(cred.getResponse().getAttestationObject()) + "\",\"transports\":[\"internal\"]}}}";
        MockHttpServletResponse r = mvc.perform(post(NativeAuthController.BASE + "/passkeys/register/verify").contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse();
        TenantContextHolder.clear();
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(201);
        return JSON.readTree(r.getContentAsString()).get("id").asString();
    }

    /** Returns the HTTP response of /passkey/verify for an assertion made by {@code device}. */
    MockHttpServletResponse passkeyLogin(ClientPlatform device) throws Exception {
        JsonNode o = ok("/passkey/options", "{\"codeChallenge\":\"" + CHALLENGE + "\",\"codeChallengeMethod\":\"S256\"}");
        JsonNode pk = o.get("publicKey");
        assertThat(pk.get("userVerification").asString()).isEqualTo("required");
        PublicKeyCredentialRequestOptions req = new PublicKeyCredentialRequestOptions(new DefaultChallenge(D64.decode(pk.get("challenge").asString())), 300_000L, pk.get("rpId").asString(),
                null, UserVerificationRequirement.REQUIRED, null);
        PublicKeyCredential<AuthenticatorAssertionResponse, ?> a = device.get(req);
        return call("/passkey/verify", assertionBody(o.get("flowId").asString(), a));
    }

    static String assertionBody(String flowId, PublicKeyCredential<AuthenticatorAssertionResponse, ?> a) {
        AuthenticatorAssertionResponse r = a.getResponse();
        return "{\"flowId\":\"" + flowId + "\",\"credential\":{\"id\":\"" + B64.encodeToString(a.getRawId()) + "\",\"rawId\":\"" + B64.encodeToString(a.getRawId())
                + "\",\"type\":\"public-key\",\"response\":{\"clientDataJSON\":\"" + B64.encodeToString(r.getClientDataJSON()) + "\",\"authenticatorData\":\""
                + B64.encodeToString(r.getAuthenticatorData()) + "\",\"signature\":\"" + B64.encodeToString(r.getSignature()) + "\""
                + (r.getUserHandle() == null ? "" : ",\"userHandle\":\"" + B64.encodeToString(r.getUserHandle()) + "\"") + "}}}";
    }

    static ClientPlatform device(String origin) { return new ClientPlatform(new Origin(origin), new WebAuthnAuthenticatorAdaptor(new PackedAuthenticator())); }

    @Test
    void passkeyRegisterSignInCounterAndRevoke() throws Exception {
        ClientPlatform phone = device(ORIGIN);
        TenantContext pharm = ctx("ten_na1", "sub-ph-1", "pharmacist");
        String id = register(phone, pharm, "Synthetic test phone");
        assertThat(audit).anyMatch(a -> a.startsWith("ten_na1|UPDATE_RBAC|sub-ph-1|Passkey registered"));

        // passkey SIGN-IN mints no token (no impersonation): a valid assertion is verified, counted and audited, then refused with method_unavailable
        MockHttpServletResponse r = passkeyLogin(phone);
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(403);
        assertThat(problemCode(r)).isEqualTo("method_unavailable");
        assertThat(r.getContentAsString()).doesNotContain("\"next\"").doesNotContain("accessToken");
        assertThat(idp.calls).noneMatch(c -> c.startsWith("password") || c.contains("impersonate"));
        assertThat(audit).anyMatch(a -> a.startsWith("ten_na1|LOGIN|sub-ph-1|Native in-app sign-in refused: passkey sign-in is not enabled"));
        long count = owner.queryForObject("select sign_count from platform.native_passkey where passkey_id = ?::uuid", Long.class, id);
        assertThat(passkeyLogin(phone).getStatus()).isEqualTo(403);
        assertThat(owner.queryForObject("select sign_count from platform.native_passkey where passkey_id = ?::uuid", Long.class, id)).isGreaterThan(count);

        // replay: a captured assertion against a new flow fails (other challenge); the same flow cannot be used twice
        JsonNode o = ok("/passkey/options", "{\"codeChallenge\":\"" + CHALLENGE + "\",\"codeChallengeMethod\":\"S256\"}");
        PublicKeyCredential<AuthenticatorAssertionResponse, ?> a = phone.get(new PublicKeyCredentialRequestOptions(new DefaultChallenge(D64.decode(o.at("/publicKey/challenge").asString())),
                300_000L, RP, null, UserVerificationRequirement.REQUIRED, null));
        assertThat(call("/passkey/verify", assertionBody(o.get("flowId").asString(), a)).getStatus()).isEqualTo(403);
        assertThat(problemCode(call("/passkey/verify", assertionBody(o.get("flowId").asString(), a)))).isEqualTo("flow_invalid");
        JsonNode o2 = ok("/passkey/options", "{\"codeChallenge\":\"" + CHALLENGE + "\",\"codeChallengeMethod\":\"S256\"}");
        assertThat(problemCode(call("/passkey/verify", assertionBody(o2.get("flowId").asString(), a)))).isEqualTo("invalid_credentials");

        // counter regression (cloned authenticator) is refused
        owner.update("update platform.native_passkey set sign_count = 1000000 where passkey_id = ?::uuid", id);
        assertThat(passkeyLogin(phone).getStatus()).isEqualTo(401);
        owner.update("update platform.native_passkey set sign_count = 0 where passkey_id = ?::uuid", id);

        // a credential made for another origin is refused
        ClientPlatform phishing = device("https://medicabria-login.example");
        phishing.setAuthenticatorAdaptor(phone.getAuthenticatorAdaptor());
        assertThat(passkeyLogin(phishing).getStatus()).isEqualTo(401);

        // list, then revoke with If-Match (stale version 412), then sign-in fails
        TenantContextHolder.set(pharm);
        mvc.perform(get(NativeAuthController.BASE + "/passkeys")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].name").value("Synthetic test phone"))
                .andExpect(jsonPath("$.items[0].version").value(1));
        mvc.perform(post(NativeAuthController.BASE + "/passkeys/" + id + "/revoke").header("If-Match", "7")).andExpect(status().isPreconditionFailed());
        mvc.perform(post(NativeAuthController.BASE + "/passkeys/" + id + "/revoke")).andExpect(status().isBadRequest());
        mvc.perform(post(NativeAuthController.BASE + "/passkeys/" + id + "/revoke").header("If-Match", "1")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("revoked"));
        mvc.perform(get(NativeAuthController.BASE + "/passkeys")).andExpect(jsonPath("$.items.length()").value(0));
        TenantContextHolder.clear();
        assertThat(problemCode(passkeyLogin(phone))).isEqualTo("invalid_credentials");
    }

    @Test
    void passkeysAndTotpAreTenantAndUserIsolated() throws Exception {
        String id = register(device(ORIGIN), ctx("ten_na1", "sub-ph-1", "pharmacist"), "Synthetic phone A");
        register(device(ORIGIN), ctx("ten_na2", "sub-nurse-2", "triage_nurse"), "Synthetic phone B");
        // RLS: tenant 2 sees only its own row, even with a direct query
        assertThat(tx.execute(ctx("ten_na2", "sub-nurse-2", "triage_nurse"), () -> app.queryForObject("select count(*) from platform.native_passkey", Long.class))).isEqualTo(1);
        assertThat(app.queryForObject("select count(*) from platform.native_passkey", Long.class)).as("no tenant bound: nothing").isZero();
        // another tenant's user and another user of the same tenant cannot list or revoke it
        TenantContextHolder.set(ctx("ten_na2", "sub-nurse-2", "triage_nurse"));
        mvc.perform(get(NativeAuthController.BASE + "/passkeys")).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].name").value("Synthetic phone B"));
        mvc.perform(post(NativeAuthController.BASE + "/passkeys/" + id + "/revoke").header("If-Match", "1")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_na1", "sub-pat-1", "patient"));
        mvc.perform(get(NativeAuthController.BASE + "/passkeys")).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(post(NativeAuthController.BASE + "/passkeys/" + id + "/revoke").header("If-Match", "1")).andExpect(status().isNotFound());
        // a registration started by one user cannot be completed by another
        TenantContextHolder.set(ctx("ten_na1", "sub-ph-1", "pharmacist"));
        String regId = JSON.readTree(mvc.perform(post(NativeAuthController.BASE + "/passkeys/register/options")).andReturn().getResponse().getContentAsString()).get("registrationId").asString();
        TenantContextHolder.set(ctx("ten_na2", "sub-nurse-2", "triage_nurse"));
        mvc.perform(post(NativeAuthController.BASE + "/passkeys/register/verify").contentType(MediaType.APPLICATION_JSON)
                .content("{\"registrationId\":\"" + regId + "\",\"name\":\"x\",\"credential\":{\"response\":{\"clientDataJSON\":\"e30\",\"attestationObject\":\"oA\"}}}"))
                .andExpect(status().isNotFound());
        // role before body: a role outside staff + patient is 403 even with a malformed body; flag OFF is 404
        TenantContextHolder.set(ctx("ten_na1", "sub-x", "fhir_partner"));
        mvc.perform(post(NativeAuthController.BASE + "/passkeys/register/verify").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        mvc.perform(get(NativeAuthController.BASE + "/otp/enroll")).andExpect(status().isForbidden());
        owner.update("update platform.tenant_feature_flags set enabled = false where tenant_id = 'ten_na2' and flag = 'api.mobile_practitioner'");
        try {
            TenantContextHolder.set(ctx("ten_na2", "sub-nurse-2", "triage_nurse"));
            mvc.perform(get(NativeAuthController.BASE + "/passkeys")).andExpect(status().isNotFound());
        } finally {
            owner.update("update platform.tenant_feature_flags set enabled = true where tenant_id = 'ten_na2' and flag = 'api.mobile_practitioner'");
        }
    }

    @Test
    void signedInTotpEnrolment() throws Exception {
        TenantContextHolder.set(ctx("ten_na1", "sub-pat-1", "patient"));
        JsonNode st = JSON.readTree(mvc.perform(get(NativeAuthController.BASE + "/otp/enroll")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(st.get("enrolled").asBoolean()).isFalse();
        byte[] secret = Totp.fromBase32(st.at("/enrollment/secret").asString());
        String eid = st.at("/enrollment/enrollmentId").asString();
        mvc.perform(post(NativeAuthController.BASE + "/otp/enroll").contentType(MediaType.APPLICATION_JSON).content("{\"enrollmentId\":\"" + eid + "\",\"code\":\"12345\"}"))
                .andExpect(status().isBadRequest());
        TenantContextHolder.set(ctx("ten_na2", "sub-nurse-2", "triage_nurse"));   // someone else's enrolment
        mvc.perform(post(NativeAuthController.BASE + "/otp/enroll").contentType(MediaType.APPLICATION_JSON).content("{\"enrollmentId\":\"" + eid + "\",\"code\":\"" + now(secret) + "\"}"))
                .andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_na1", "sub-pat-1", "patient"));
        mvc.perform(post(NativeAuthController.BASE + "/otp/enroll").contentType(MediaType.APPLICATION_JSON).content("{\"enrollmentId\":\"" + eid + "\",\"code\":\"" + now(secret) + "\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.enrolled").value(true));
        mvc.perform(get(NativeAuthController.BASE + "/otp/enroll")).andExpect(jsonPath("$.enrolled").value(true)).andExpect(jsonPath("$.enrollment").doesNotExist());
        TenantContextHolder.clear();
        // sign-in now asks for it
        String flow = start("awa.synthetic@example.test");
        assertThat(password(flow, "Pat-pass-1").get("next").asString()).isEqualTo("otp");
        clock.plus(Duration.ofSeconds(30));
        assertThat(ok("/otp", "{\"flowId\":\"" + flow + "\",\"code\":\"" + now(secret) + "\"}").get("next").asString()).isEqualTo("code");
        assertThat(audit).anyMatch(a -> a.startsWith("ten_na1|LOGIN|sub-pat-1|Native in-app sign-in succeeded (password+app-totp)"));
    }
}
