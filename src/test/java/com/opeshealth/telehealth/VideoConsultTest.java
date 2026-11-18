package com.opeshealth.telehealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.api.ProblemAdvice;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.telehealth.api.TelehealthController;
import com.opeshealth.telehealth.api.TelehealthProblemAdvice;
import com.opeshealth.telehealth.application.IceConfig;
import com.opeshealth.telehealth.application.VideoConsultService;
import com.opeshealth.telehealth.infrastructure.JdbcVideoStore;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Module 47 on real PostgreSQL as the NOBYPASSRLS app role. Synthetic data only. */
class VideoConsultTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate owner;
    private static MockMvc mvc;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> AUDITS = new ArrayList<>();
    private static final String B = "/api/v1/telehealth";
    private static int n;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations("classpath:db/migration/platform", "classpath:db/migration/telehealth").load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE tele_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_t1','T1'), ('ten_t2','T2'), ('ten_t3','T3')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_t1','api.video_consultation',true), ('ten_t2','api.video_consultation',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("tele_login", "postgres"), "tele_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var ice = new IceConfig(List.of("stun:stun.example.test:3478"), List.of("turn:turn.example.test:3478"), "env:X", 600, ref -> Optional.of("synthetic-shared-secret"));
        var svc = new VideoConsultService(new JdbcTenantFeatureFlags(tx, app), tx, new JdbcVideoStore(app), (ctx, f, a, e, d) -> AUDITS.add(a + "|" + d), ice, Duration.ofMinutes(5));
        mvc = MockMvcBuilders.standaloneSetup(new TelehealthController(svc)).setControllerAdvice(new ProblemAdvice(), new TelehealthProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static void as(String tenant, String actor, String role) { TenantContextHolder.set(new TenantContext(tenant, Set.of("*"), actor, Set.of(role), false)); }

    private static String k() { return "k" + (++n); }

    private static JsonNode json(org.springframework.test.web.servlet.ResultActions r) throws Exception { return JSON.readTree(r.andReturn().getResponse().getContentAsString()); }

    private JsonNode postOk(String url, String body, int status) throws Exception {
        var r = mvc.perform(post(B + url).header("Idempotency-Key", k()).contentType("application/json").content(body));
        r.andExpect(status().is(status));
        return json(r);
    }

    private JsonNode session(boolean recording) throws Exception {
        return postOk("/sessions", "{\"patientId\":\"P-SYN-1\",\"recordingRequested\":" + recording + "}", 201);
    }

    @Test
    void flagOffIs404AndRoleIsCheckedBeforeBody() throws Exception {
        as("ten_t3", "u", "nurse");
        mvc.perform(post(B + "/sessions").header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isNotFound());
        mvc.perform(post(B + "/join").contentType("application/json").content("{}")).andExpect(status().isNotFound());
        as("ten_t1", "u", "nurse");
        mvc.perform(post(B + "/sessions").header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isForbidden());
        as("ten_t1", "u", "patient");
        mvc.perform(post(B + "/sessions").header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isForbidden());
        as("ten_t1", "u", "clinician");
        mvc.perform(post(B + "/sessions").header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isBadRequest());
        mvc.perform(post(B + "/sessions").contentType("application/json").content("{\"patientId\":\"p\"}")).andExpect(status().isBadRequest());   // Idempotency-Key required
    }

    @Test
    void createIsIdempotent() throws Exception {
        as("ten_t1", "doc", "clinician");
        String key = k(), body = "{\"patientId\":\"P-SYN-2\"}";
        var a = json(mvc.perform(post(B + "/sessions").header("Idempotency-Key", key).contentType("application/json").content(body)));
        var b = json(mvc.perform(post(B + "/sessions").header("Idempotency-Key", key).contentType("application/json").content(body)));
        assertThat(b.get("id").asString()).isEqualTo(a.get("id").asString());
        mvc.perform(post(B + "/sessions").header("Idempotency-Key", key).contentType("application/json").content("{\"patientId\":\"P-SYN-3\"}")).andExpect(status().isConflict());
    }

    @Test
    void consentBeforeStartTokenSingleUseSignallingAndPurge() throws Exception {
        as("ten_t1", "doc", "clinician");
        var s = session(false);
        String id = s.get("id").asString();
        var doc = postOk("/sessions/" + id + "/participants", "{\"role\":\"CLINICIAN\",\"displayName\":\"Dr Synthetic\",\"userRef\":\"doc\"}", 201);
        var pat = postOk("/sessions/" + id + "/participants", "{\"role\":\"PATIENT\",\"displayName\":\"Pat Synthetic\",\"userRef\":\"pat\"}", 201);
        // no consent -> cannot start
        mvc.perform(post(B + "/sessions/" + id + "/start").header("If-Match", "1")).andExpect(status().isConflict());
        mvc.perform(post(B + "/sessions/" + id + "/start")).andExpect(status().isBadRequest());   // If-Match required
        postOk("/sessions/" + id + "/consents", "{\"consentToVideo\":false,\"givenBy\":\"x\",\"relationship\":\"self\",\"statementVersion\":\"v1\"}", 400);
        postOk("/sessions/" + id + "/consents", "{\"consentToVideo\":true,\"givenBy\":\"Pat Synthetic\",\"relationship\":\"self\",\"statementVersion\":\"v1\"}", 201);
        mvc.perform(post(B + "/sessions/" + id + "/start").header("If-Match", "9")).andExpect(status().isPreconditionFailed());
        // a token cannot be redeemed before the session is ACTIVE
        String t0 = json(mvc.perform(post(B + "/sessions/" + id + "/participants/" + pat.get("id").asString() + "/join-token"))).get("token").asString();
        as("ten_t1", "pat", "patient");
        mvc.perform(post(B + "/join").contentType("application/json").content("{\"token\":\"" + t0 + "\"}")).andExpect(status().isConflict());
        as("ten_t1", "doc", "clinician");
        var started = json(mvc.perform(post(B + "/sessions/" + id + "/start").header("If-Match", "1")).andExpect(status().isOk()));
        assertThat(started.get("status").asString()).isEqualTo("ACTIVE");
        // tokens: only the hash is stored
        String tc = json(mvc.perform(post(B + "/sessions/" + id + "/participants/" + doc.get("id").asString() + "/join-token"))).get("token").asString();
        String tp = json(mvc.perform(post(B + "/sessions/" + id + "/participants/" + pat.get("id").asString() + "/join-token"))).get("token").asString();
        assertThat(owner.queryForObject("select count(*) from telehealth.video_join_token where token_hash in (?, ?)", Integer.class, tc, tp)).isZero();
        // wrong user cannot burn it; right user redeems once
        as("ten_t1", "intruder", "patient");
        mvc.perform(post(B + "/join").contentType("application/json").content("{\"token\":\"" + tp + "\"}")).andExpect(status().isForbidden());
        as("ten_t1", "pat", "patient");
        var joined = json(mvc.perform(post(B + "/join").contentType("application/json").content("{\"token\":\"" + tp + "\"}")).andExpect(status().isOk()));
        assertThat(joined.get("iceServers").size()).isEqualTo(2);
        assertThat(joined.get("iceServers").get(1).get("username").asString()).endsWith(":" + pat.get("id").asString());
        mvc.perform(post(B + "/join").contentType("application/json").content("{\"token\":\"" + tp + "\"}")).andExpect(status().isForbidden());   // single use
        // expired token
        as("ten_t1", "doc", "clinician");
        String te = json(mvc.perform(post(B + "/sessions/" + id + "/participants/" + doc.get("id").asString() + "/join-token"))).get("token").asString();
        owner.update("update telehealth.video_join_token set expires_at = now() - interval '1 minute' where token_hash = ?", com.opeshealth.platform.application.IdempotencyKeys.sha256(te));
        mvc.perform(post(B + "/join").contentType("application/json").content("{\"token\":\"" + te + "\"}")).andExpect(status().isForbidden());
        mvc.perform(post(B + "/join").contentType("application/json").content("{\"token\":\"" + tc + "\"}")).andExpect(status().isOk());
        // signalling
        String sdp = "v=0\\r\\no=- 1 1 IN IP4 192.0.2.1\\r\\ns=-\\r\\n";
        String offer = "{\"toParticipantId\":\"" + pat.get("id").asString() + "\",\"kind\":\"OFFER\",\"payload\":\"" + sdp + "\"}";
        mvc.perform(post(B + "/sessions/" + id + "/signals").contentType("application/json").content(offer)).andExpect(status().isCreated());
        mvc.perform(post(B + "/sessions/" + id + "/signals").contentType("application/json").content(offer.replace("v=0", "hello"))).andExpect(status().isBadRequest());
        mvc.perform(post(B + "/sessions/" + id + "/signals").contentType("application/json").content("{\"toParticipantId\":\"" + pat.get("id").asString() + "\",\"kind\":\"CANDIDATE\",\"payload\":\"candidate:1 1 udp 2122 192.0.2.1 5000 typ host\"}")).andExpect(status().isCreated());
        mvc.perform(post(B + "/sessions/" + id + "/signals").contentType("application/json").content("{\"toParticipantId\":\"" + pat.get("id").asString() + "\",\"kind\":\"CANDIDATE\",\"payload\":\"not a candidate\"}")).andExpect(status().isBadRequest());
        as("ten_t1", "pat", "patient");
        var got = json(mvc.perform(get(B + "/sessions/" + id + "/signals")).andExpect(status().isOk()));
        assertThat(got.get("items").size()).isEqualTo(2);
        assertThat(json(mvc.perform(get(B + "/sessions/" + id + "/signals").param("after", got.get("items").get(1).get("seq").asString()))).get("items").size()).isZero();
        as("ten_t1", "doc", "clinician");
        assertThat(json(mvc.perform(get(B + "/sessions/" + id + "/signals"))).get("items").size()).isZero();   // addressed to the other side only
        // other tenant sees nothing
        as("ten_t2", "doc", "clinician");
        mvc.perform(get(B + "/sessions/" + id)).andExpect(status().isNotFound());
        mvc.perform(get(B + "/sessions/" + id + "/signals")).andExpect(status().isNotFound());
        // end purges the SDP/ICE messages
        as("ten_t1", "doc", "clinician");
        mvc.perform(post(B + "/sessions/" + id + "/end").header("If-Match", "2")).andExpect(status().isOk());
        assertThat(owner.queryForObject("select count(*) from telehealth.video_signal where session_id = ?::uuid", Integer.class, id)).isZero();
        assertThat(AUDITS).noneMatch(a -> a.contains(tp) || a.contains("Synthetic"));
    }

    @Test
    void recordingNeedsTenantSettingAndItsOwnConsent() throws Exception {
        as("ten_t1", "adm", "admin");
        mvc.perform(post(B + "/sessions").header("Idempotency-Key", k()).contentType("application/json").content("{\"patientId\":\"p\",\"recordingRequested\":true}")).andExpect(status().isBadRequest());
        assertThat(json(mvc.perform(get(B + "/settings"))).get("recordingAllowed").asBoolean()).isFalse();
        mvc.perform(put(B + "/settings").header("If-Match", "0").contentType("application/json").content("{\"recordingAllowed\":true}")).andExpect(status().isOk());
        mvc.perform(put(B + "/settings").header("If-Match", "0").contentType("application/json").content("{\"recordingAllowed\":false}")).andExpect(status().isPreconditionFailed());
        as("ten_t1", "doc", "clinician");
        mvc.perform(get(B + "/settings")).andExpect(status().isForbidden());
        var s = session(true);
        String id = s.get("id").asString();
        postOk("/sessions/" + id + "/participants", "{\"role\":\"CLINICIAN\",\"displayName\":\"D\"}", 201);
        postOk("/sessions/" + id + "/consents", "{\"consentToVideo\":true,\"givenBy\":\"P\",\"relationship\":\"self\",\"statementVersion\":\"v1\"}", 201);
        mvc.perform(post(B + "/sessions/" + id + "/start").header("If-Match", "1")).andExpect(status().isConflict());   // no recording consent
        postOk("/sessions/" + id + "/consents", "{\"consentToVideo\":true,\"consentToRecording\":true,\"givenBy\":\"P\",\"relationship\":\"self\",\"statementVersion\":\"v1\"}", 201);
        mvc.perform(post(B + "/sessions/" + id + "/start").header("If-Match", "1")).andExpect(status().isOk());
        assertThatConsentIsInsertOnly();
        // other tenant has no recording permission
        as("ten_t2", "doc", "clinician");
        mvc.perform(post(B + "/sessions").header("Idempotency-Key", k()).contentType("application/json").content("{\"patientId\":\"p\",\"recordingRequested\":true}")).andExpect(status().isBadRequest());
    }

    private static void assertThatConsentIsInsertOnly() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> owner.update("update telehealth.video_consent set given_by = 'x'")).rootCause().hasMessageContaining("insert-only");
    }

    @Test
    void turnCredentialMatchesRfc2202HmacSha1VectorAndStunOnlyWithoutSecret() {
        assertThat(IceConfig.hmacSha1("Jefe", "what do ya want for nothing?")).isEqualTo(java.util.Base64.getEncoder().encodeToString(java.util.HexFormat.of().parseHex("effcdf6ae5eb2fa2d27416d5f184df9c259a7c79")));
        var noSecret = new IceConfig(List.of("stun:s.example.test"), List.of("turn:t.example.test"), "env:MISSING", 600, ref -> Optional.empty());
        var servers = noSecret.serversFor("p", Instant.now());
        assertThat(servers).hasSize(1);
        assertThat(servers.get(0).credential()).isNull();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new IceConfig(List.of("http://bad"), List.of(), null, 1)).isInstanceOf(IllegalArgumentException.class);
    }
}
