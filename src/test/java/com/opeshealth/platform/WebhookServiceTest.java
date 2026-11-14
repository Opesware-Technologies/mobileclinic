package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.api.WebhookProblemAdvice;
import com.opeshealth.platform.api.WebhooksController;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.WebhookDispatcher;
import com.opeshealth.platform.application.WebhookEventCatalogue;
import com.opeshealth.platform.application.WebhookException;
import com.opeshealth.platform.application.WebhookException.Kind;
import com.opeshealth.platform.application.WebhookPorts.*;
import com.opeshealth.platform.application.WebhookService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.domain.WebhookRetryPolicy;
import com.opeshealth.platform.domain.WebhookSignature;
import com.opeshealth.platform.domain.WebhookUrlPolicy;
import com.opeshealth.platform.infrastructure.messaging.AesGcmSecretCipher;
import com.opeshealth.platform.infrastructure.messaging.WebhookConfig;
import com.opeshealth.platform.infrastructure.messaging.WebhookDeliveryJob;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.JdbcWebhookRepository;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.net.InetAddress;
import java.net.URI;
import java.sql.Connection;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Outbound webhooks on real PostgreSQL as the NOBYPASSRLS app role. The HTTP client is a fake: no test touches the network. */
class WebhookServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static WebhookService service;
    private static WebhookDispatcher dispatcher;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Fake http = new Fake();
    private static final MutableClock clock = new MutableClock(Instant.parse("2026-03-01T00:00:00Z"));
    private static final Map<String, String> DNS = new ConcurrentHashMap<>();
    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String URL = "https://partner.example.com/hooks";
    private static final WebhookRetryPolicy RETRY = new WebhookRetryPolicy(3, Duration.ofSeconds(30), Duration.ofHours(1));

    static final class MutableClock extends Clock {
        volatile Instant now;
        MutableClock(Instant now) { this.now = now; }
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
        void advance(Duration d) { now = now.plus(d); }
    }

    record Call(URI url, Map<String, String> headers, String body) {}

    static final class Fake implements WebhookHttpClient {
        final List<Call> calls = new ArrayList<>();
        int status = 200;
        boolean throwTransport = false;
        @Override public Response post(URI url, Map<String, String> headers, String body, Duration timeout) {
            calls.add(new Call(url, headers, body));
            if (throwTransport) throw new TransportException("connection failed: ConnectException");
            return new Response(status);
        }
        void reset() { calls.clear(); status = 200; throwTransport = false; }
    }

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(WebhookServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE wh_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_w' || g, 'W' || g FROM generate_series(1, 12) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) SELECT 'ten_w' || g, 'api.webhooks', true FROM generate_series(1, 8) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("wh_login", "postgres"), "wh_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var repo = new JdbcWebhookRepository(app);
        var cipher = new AesGcmSecretCipher(KEY);
        DNS.put("partner.example.com", "93.184.216.34");
        var policy = new WebhookUrlPolicy(host -> {
            String ip = DNS.get(host);
            if (ip == null) throw new java.net.UnknownHostException(host);
            return new InetAddress[] {InetAddress.getByName(ip)};
        });
        service = new WebhookService(tx, repo, policy, cipher, WebhookEventCatalogue.fromClasspath(), new JdbcIdempotencyKeys(app), clock);
        dispatcher = new WebhookDispatcher(tx, repo, http, cipher, policy, RETRY, flags, clock, Duration.ZERO, Duration.ofMinutes(5), Duration.ofSeconds(5), 50);
        mvc = MockMvcBuilders.standaloneSetup(new WebhooksController(service, flags)).setControllerAdvice(new WebhookProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() {
        TenantContextHolder.clear();
        http.reset();
        DNS.put("partner.example.com", "93.184.216.34");
    }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false); }

    private static TenantContext admin(String tenant) { return ctx(tenant, "admin"); }

    private static void as(String tenant, String role) { TenantContextHolder.set(ctx(tenant, role)); }

    private static WebhookService.Created subscribe(String tenant, String... types) {
        return service.create(admin(tenant), new WebhookService.Input(URL, List.of(types), "test"), UUID.randomUUID().toString());
    }

    private static void emit(String tenant, String type, String aggregateId, Instant at, String payload) {
        tx.execute(admin(tenant), () -> app.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload, occurred_at) values (?, ?, 'f1', 'patient', ?, ?, ?::jsonb, ?)",
                UUID.randomUUID(), tenant, aggregateId, type, payload, Timestamp.from(at)));
    }

    private static int count(String tenant, String sql) { return tx.execute(admin(tenant), () -> app.queryForObject(sql, Integer.class)); }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    // ---- subscriptions -------------------------------------------------------------------------------------------------------------------------

    @Test
    void creationValidatesUrlAndEventTypesAndRoleAndShowsTheSecretOnceEncryptedAtRest() {
        var a = admin("ten_w1");
        for (String bad : List.of("http://partner.example.com/h", "https://127.0.0.1/h", "https://169.254.169.254/x", "https://localhost/h", "https://[::1]/h", "https://unknown.example.org/h")) {
            assertThat(failure(() -> service.create(a, new WebhookService.Input(bad, List.of("patient_access.patient.registered"), null), "k-" + bad)).kind()).as(bad).isEqualTo(Kind.INVALID);
        }
        assertThat(failure(() -> service.create(a, new WebhookService.Input(URL, List.of("patient_access.patient.unknown"), null), "k1")).kind()).isEqualTo(Kind.INVALID);
        assertThat(failure(() -> service.create(a, new WebhookService.Input(URL, List.of(), null), "k2")).kind()).isEqualTo(Kind.INVALID);
        assertThat(failure(() -> service.create(a, new WebhookService.Input(URL, List.of("*"), null), "k3")).kind()).as("no wildcard: only catalogue types").isEqualTo(Kind.INVALID);
        assertThat(failure(() -> service.create(a, new WebhookService.Input(URL, List.of("patient_access.patient.registered"), null), null)).kind()).as("Idempotency-Key required").isEqualTo(Kind.INVALID);
        assertThat(failure(() -> service.create(ctx("ten_w1", "clinician"), new WebhookService.Input(URL, List.of("patient_access.patient.registered"), null), "k4")).kind()).isEqualTo(Kind.FORBIDDEN);

        var c = subscribe("ten_w1", "patient_access.patient.registered");
        assertThat(c.secret()).startsWith("whsec_").hasSize(6 + 64);
        assertThat(c.subscription().secretFingerprint()).hasSize(8);
        String stored = tx.execute(a, () -> app.queryForObject("select secret_ciphertext from platform.webhook_subscriptions where id = ?::uuid", String.class, c.subscription().id()));
        assertThat(stored).startsWith("v1:").doesNotContain(c.secret());
        assertThat(new AesGcmSecretCipher(KEY).decrypt(stored)).isEqualTo(c.secret());
        // the read model never carries the secret
        assertThat(service.get(a, c.subscription().id()).toString()).doesNotContain(c.secret());
        assertThat(failure(() -> service.get(ctx("ten_w1", "clinician"), c.subscription().id())).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void idempotentCreateReplaysWithoutTheSecretAndRejectsADifferentRequest() {
        var a = admin("ten_w1");
        var in = new WebhookService.Input(URL, List.of("patient_access.patient.registered"), "d");
        var first = service.create(a, in, "idem-1");
        var replay = service.create(a, in, "idem-1");
        assertThat(replay.subscription().id()).isEqualTo(first.subscription().id());
        assertThat(replay.secret()).isNull();
        assertThat(failure(() -> service.create(a, new WebhookService.Input(URL, List.of("patient_access.patient.updated"), "d"), "idem-1")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
    }

    @Test
    void rotationIssuesANewSecretAndTheOldOneNoLongerSigns() {
        var a = admin("ten_w2");
        var c = subscribe("ten_w2", "patient_access.patient.registered");
        var r = service.rotateSecret(a, c.subscription().id());
        assertThat(r.secret()).isNotEqualTo(c.secret());
        assertThat(r.subscription().secretFingerprint()).isNotEqualTo(c.subscription().secretFingerprint());
        var stored = tx.execute(a, () -> app.queryForObject("select secret_ciphertext from platform.webhook_subscriptions where id = ?::uuid", String.class, c.subscription().id()));
        assertThat(new AesGcmSecretCipher(KEY).decrypt(stored)).isEqualTo(r.secret());
    }

    @Test
    void updateRevalidatesTheUrlAndDisablingStopsDeliveries() {
        var a = admin("ten_w3");
        var c = subscribe("ten_w3", "patient_access.patient.registered");
        assertThat(failure(() -> service.update(a, c.subscription().id(), new WebhookService.Input("https://10.0.0.1/h", List.of("patient_access.patient.registered"), null), SubscriptionStatus.ACTIVE)).kind()).isEqualTo(Kind.INVALID);
        var u = service.update(a, c.subscription().id(), new WebhookService.Input(URL + "/v2", List.of("patient_access.patient.updated"), null), SubscriptionStatus.PAUSED);
        assertThat(u.status()).isEqualTo(SubscriptionStatus.PAUSED);
        assertThat(u.version()).isEqualTo(2);
        emit("ten_w3", "patient_access.patient.updated", "p1", clock.instant().plusSeconds(1), "{}");
        clock.advance(Duration.ofSeconds(5));
        assertThat(dispatcher.runOnce(a).queued()).as("paused subscriptions get no deliveries").isZero();
    }

    // ---- tenant isolation ----------------------------------------------------------------------------------------------------------------------

    @Test
    void rlsIsolatesSubscriptionsDeliveriesAndAttemptsOnReadAndWrite() {
        var c = subscribe("ten_w4", "patient_access.patient.registered");
        emit("ten_w4", "patient_access.patient.registered", "p1", clock.instant().plusSeconds(1), "{}");
        clock.advance(Duration.ofSeconds(5));
        dispatcher.runOnce(admin("ten_w4"));
        assertThat(count("ten_w4", "select count(*) from platform.webhook_deliveries")).isEqualTo(1);
        var other = admin("ten_w5");
        assertThat(failure(() -> service.get(other, c.subscription().id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(service.list(other, null, 50).items()).isEmpty();
        assertThat(service.deliveries(other, null, null, null, 50).items()).isEmpty();
        assertThat(count("ten_w5", "select count(*) from platform.webhook_delivery_attempts")).isZero();
        assertThat(failure(() -> service.rotateSecret(other, c.subscription().id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(failure(() -> service.update(other, c.subscription().id(), new WebhookService.Input(URL, List.of("patient_access.patient.registered"), null), SubscriptionStatus.DISABLED)).kind()).isEqualTo(Kind.NOT_FOUND);
        // write isolation: a row for another tenant cannot be inserted under this tenant's binding
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into platform.webhook_subscriptions (tenant_id, id, url, event_types, secret_ciphertext, secret_fingerprint, created_by) values ('ten_w4', ?::uuid, 'https://x.example.com', array['a'], 'c', 'f', 'u')", UUID.randomUUID())))
                .isInstanceOf(DataAccessException.class);
        // the other tenant's worker run touches nothing of tenant 4
        assertThat(dispatcher.runOnce(other).delivered()).isZero();
    }

    @Test
    void theAttemptLogIsAppendOnlyForTheAppRole() {
        var a = admin("ten_w6");
        subscribe("ten_w6", "patient_access.patient.registered");
        emit("ten_w6", "patient_access.patient.registered", "p1", clock.instant().plusSeconds(1), "{}");
        clock.advance(Duration.ofSeconds(5));
        dispatcher.runOnce(a);
        assertThat(count("ten_w6", "select count(*) from platform.webhook_delivery_attempts")).isEqualTo(1);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update platform.webhook_delivery_attempts set outcome = 'success'"))).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from platform.webhook_delivery_attempts"))).isInstanceOf(DataAccessException.class);
        assertThat(count("ten_w6", "select count(*) from platform.webhook_delivery_attempts")).isEqualTo(1);
    }

    // ---- delivery ------------------------------------------------------------------------------------------------------------------------------

    @Test
    void deliversSignedIdsOnlyPayloadsToMatchingSubscriptionsFromTheirCreationOnward() throws Exception {
        var a = admin("ten_w7");
        // an event BEFORE the subscription exists is never back-filled
        emit("ten_w7", "patient_access.patient.registered", "old", clock.instant().minusSeconds(60), "{}");
        var c = subscribe("ten_w7", "patient_access.patient.registered");
        emit("ten_w7", "patient_access.patient.registered", "p-new", clock.instant().plusSeconds(1),
                "{\"fullName\":\"PHI-NAME-VALUE\",\"phone\":\"+237600000000\",\"diagnosis\":\"PHI-DIAGNOSIS\"}");
        emit("ten_w7", "patient_access.patient.updated", "p-other", clock.instant().plusSeconds(2), "{}"); // not in the filter
        clock.advance(Duration.ofSeconds(10));
        var r = dispatcher.runOnce(a);
        assertThat(r.queued()).isEqualTo(1);
        assertThat(r.delivered()).isEqualTo(1);
        assertThat(http.calls).hasSize(1);
        Call call = http.calls.get(0);
        assertThat(call.url().toString()).isEqualTo(URL);
        String hdr = call.headers().get(WebhookSignature.HEADER);
        assertThat(WebhookSignature.verify(c.secret(), hdr, call.body(), clock.instant(), WebhookSignature.DEFAULT_TOLERANCE)).isTrue();
        assertThat(WebhookSignature.verify(c.secret(), hdr, call.body(), clock.instant().plus(Duration.ofMinutes(10)), WebhookSignature.DEFAULT_TOLERANCE)).as("replay window").isFalse();
        assertThat(call.headers()).containsKeys("Opes-Event-Id", "Opes-Delivery-Id", "Opes-Event-Type");
        JsonNode b = JSON.readTree(call.body());
        assertThat(b.get("type").asString()).isEqualTo("patient_access.patient.registered");
        assertThat(b.get("data").get("aggregateId").asString()).isEqualTo("p-new");
        assertThat(b.get("tenantId").asString()).isEqualTo("ten_w7");
        assertThat(call.body()).doesNotContain("PHI-NAME-VALUE").doesNotContain("+237600000000").doesNotContain("PHI-DIAGNOSIS");
        var ds = service.deliveries(a, c.subscription().id(), null, null, 10).items();
        assertThat(ds).hasSize(1);
        assertThat(ds.get(0).status()).isEqualTo(DeliveryStatus.DELIVERED);
        // a second run must not send it again (at-least-once, but not duplicated by us), nor re-fan-out
        assertThat(dispatcher.runOnce(a)).isEqualTo(new WebhookDispatcher.Result(0, 0, 0, 0));
        assertThat(http.calls).hasSize(1);
    }

    @Test
    void failuresRetryWithExponentialBackoffThenDeadLetterAndManualRedeliveryStartsAFreshCycle() {
        var a = admin("ten_w8");
        var c = subscribe("ten_w8", "patient_access.patient.registered");
        emit("ten_w8", "patient_access.patient.registered", "p1", clock.instant().plusSeconds(1), "{}");
        clock.advance(Duration.ofSeconds(5));
        http.status = 500;
        dispatcher.runOnce(a);
        var d = service.deliveries(a, c.subscription().id(), null, null, 10).items().get(0);
        assertThat(d.status()).isEqualTo(DeliveryStatus.RETRYING);
        assertThat(d.lastStatusCode()).isEqualTo(500);
        assertThat(d.nextAttemptAt()).isEqualTo(clock.instant().plusSeconds(30));
        // not due yet
        assertThat(dispatcher.runOnce(a).failed()).isZero();
        assertThat(http.calls).hasSize(1);
        clock.advance(Duration.ofSeconds(31));
        http.throwTransport = true;
        dispatcher.runOnce(a);
        d = service.delivery(a, d.id()).delivery();
        assertThat(d.status()).isEqualTo(DeliveryStatus.RETRYING);
        assertThat(d.nextAttemptAt()).isEqualTo(clock.instant().plusSeconds(60)); // doubled
        clock.advance(Duration.ofSeconds(61));
        var last = dispatcher.runOnce(a);
        assertThat(last.dead()).isEqualTo(1);
        var detail = service.delivery(a, d.id());
        assertThat(detail.delivery().status()).isEqualTo(DeliveryStatus.DEAD);
        assertThat(detail.delivery().nextAttemptAt()).isNull();
        assertThat(detail.attempts()).extracting(Attempt::attemptNo).containsExactly(1, 2, 3);
        assertThat(detail.attempts()).extracting(Attempt::outcome).containsOnly("failure");
        // dead deliveries are not retried by the worker
        clock.advance(Duration.ofDays(1));
        http.reset();
        assertThat(dispatcher.runOnce(a).failed()).isZero();
        assertThat(http.calls).isEmpty();
        // manual redelivery
        final String did = d.id();
        var queued = service.redeliver(a, did);
        assertThat(queued.status()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(failure(() -> service.redeliver(a, did)).kind()).as("already queued").isEqualTo(Kind.CONFLICT);
        assertThat(dispatcher.runOnce(a).delivered()).isEqualTo(1);
        detail = service.delivery(a, did);
        assertThat(detail.delivery().status()).isEqualTo(DeliveryStatus.DELIVERED);
        assertThat(detail.attempts()).extracting(Attempt::attemptNo).containsExactly(1, 2, 3, 4); // earlier attempts kept
        assertThat(failure(() -> service.redeliver(ctx("ten_w8", "clinician"), did)).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void aTargetThatTurnsPrivateAfterRegistrationIsBlockedAtSendTimeAndNeverCalled() {
        var a = admin("ten_w1");
        var c = subscribe("ten_w1", "patient_access.patient.updated");
        emit("ten_w1", "patient_access.patient.updated", "pX", clock.instant().plusSeconds(1), "{}");
        clock.advance(Duration.ofSeconds(5));
        DNS.put("partner.example.com", "10.9.9.9"); // DNS rebinding after registration
        dispatcher.runOnce(a);
        assertThat(http.calls).isEmpty();
        var d = service.deliveries(a, c.subscription().id(), null, null, 10).items().get(0);
        var detail = service.delivery(a, d.id());
        assertThat(detail.attempts()).extracting(Attempt::outcome).containsExactly("blocked");
        assertThat(detail.attempts().get(0).error()).startsWith("target refused");
        assertThat(detail.delivery().status()).isEqualTo(DeliveryStatus.RETRYING);
    }

    @Test
    void aTenantWithTheFlagOffIsSkippedByTheWorker() {
        var off = admin("ten_w10"); // no api.webhooks row
        var c = service.create(off, new WebhookService.Input(URL, List.of("patient_access.patient.registered"), null), "off-1"); // service layer is flag-agnostic; the HTTP gate and worker enforce it
        emit("ten_w10", "patient_access.patient.registered", "p1", clock.instant().plusSeconds(1), "{}");
        clock.advance(Duration.ofSeconds(5));
        assertThat(dispatcher.runOnce(off)).isEqualTo(new WebhookDispatcher.Result(0, 0, 0, 0));
        assertThat(http.calls).isEmpty();
        assertThat(c.subscription().id()).isNotNull();
    }

    // ---- HTTP ----------------------------------------------------------------------------------------------------------------------------------

    @Test
    void restFlagOffIs404AndFlagOnWorksEndToEnd() throws Exception {
        as("ten_w10", "admin");
        mvc.perform(get("/api/v1/platform/webhooks/subscriptions")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/platform/webhooks/event-types")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/platform/webhooks/subscriptions").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "x")
                .content("{\"url\":\"" + URL + "\",\"eventTypes\":[\"patient_access.patient.registered\"]}")).andExpect(status().isNotFound());

        as("ten_w9", "admin"); // flag row absent for ten_w9 -> still OFF
        mvc.perform(get("/api/v1/platform/webhooks/deliveries")).andExpect(status().isNotFound());

        as("ten_w1", "admin");
        mvc.perform(post("/api/v1/platform/webhooks/subscriptions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\":\"" + URL + "\",\"eventTypes\":[\"patient_access.patient.registered\"]}")).andExpect(status().isBadRequest());
        var created = mvc.perform(post("/api/v1/platform/webhooks/subscriptions").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "rest-1")
                .content("{\"url\":\"" + URL + "\",\"eventTypes\":[\"patient_access.patient.registered\",\"patient_access.patient.updated\"],\"description\":\"d\"}"));
        created.andExpect(status().isCreated());
        JsonNode cj = body(created);
        String id = cj.get("subscription").get("id").asString();
        assertThat(cj.get("secret").asString()).startsWith("whsec_");
        mvc.perform(post("/api/v1/platform/webhooks/subscriptions").contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", "rest-bad").content("{\"url\":\"https://192.168.0.10/h\",\"eventTypes\":[\"patient_access.patient.registered\"]}"))
                .andExpect(status().isBadRequest());
        var got = mvc.perform(get("/api/v1/platform/webhooks/subscriptions/" + id)).andExpect(status().isOk());
        assertThat(got.andReturn().getResponse().getContentAsString()).doesNotContain(cj.get("secret").asString()).doesNotContain("secret\"");
        mvc.perform(get("/api/v1/platform/webhooks/subscriptions/not-a-uuid")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/platform/webhooks/subscriptions?limit=1")).andExpect(status().isOk());
        var types = body(mvc.perform(get("/api/v1/platform/webhooks/event-types")).andExpect(status().isOk()));
        assertThat(types.get("eventTypes").toString()).contains("patient_access.patient.registered");
        mvc.perform(put("/api/v1/platform/webhooks/subscriptions/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\":\"" + URL + "\",\"eventTypes\":[\"patient_access.patient.registered\"],\"status\":\"paused\"}")).andExpect(status().isOk());
        mvc.perform(put("/api/v1/platform/webhooks/subscriptions/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\":\"" + URL + "\",\"eventTypes\":[\"patient_access.patient.registered\"],\"status\":\"bogus\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/platform/webhooks/subscriptions/" + id + "/rotate-secret")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/platform/webhooks/deliveries?status=bogus")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/platform/webhooks/deliveries?cursor=junk")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/platform/webhooks/deliveries/" + UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/platform/webhooks/deliveries/" + UUID.randomUUID() + "/redeliver")).andExpect(status().isNotFound());

        as("ten_w1", "clinician");
        mvc.perform(get("/api/v1/platform/webhooks/subscriptions")).andExpect(status().isForbidden());
        // another tenant (flag ON) cannot see it
        as("ten_w2", "admin");
        mvc.perform(get("/api/v1/platform/webhooks/subscriptions/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void deliveryListPaginatesNewestFirstAndRedeliverIsAcceptedOverHttp() throws Exception {
        var a = admin("ten_w3");
        var c = subscribe("ten_w3", "patient_access.patient.registered");
        for (int i = 0; i < 3; i++) emit("ten_w3", "patient_access.patient.registered", "pg" + i, clock.instant().plusSeconds(1 + i), "{}");
        clock.advance(Duration.ofSeconds(10));
        dispatcher.runOnce(a);
        as("ten_w3", "admin");
        var p1 = body(mvc.perform(get("/api/v1/platform/webhooks/deliveries?limit=2&subscriptionId=" + c.subscription().id())).andExpect(status().isOk()));
        assertThat(p1.get("items")).hasSize(2);
        String next = p1.get("nextCursor").asString();
        var p2 = body(mvc.perform(get("/api/v1/platform/webhooks/deliveries?limit=2&cursor=" + next)).andExpect(status().isOk()));
        assertThat(p2.get("items").size()).isGreaterThanOrEqualTo(1);
        String firstId = p1.get("items").get(0).get("id").asString();
        assertThat(p2.toString()).doesNotContain(firstId);
        mvc.perform(post("/api/v1/platform/webhooks/deliveries/" + firstId + "/redeliver")).andExpect(status().isAccepted());
        mvc.perform(post("/api/v1/platform/webhooks/deliveries/" + firstId + "/redeliver")).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/platform/webhooks/deliveries/" + firstId)).andExpect(status().isOk());
    }

    // ---- wiring --------------------------------------------------------------------------------------------------------------------------------

    @Test
    void theDeliveryJobExistsOnlyWhenExplicitlyEnabled() {
        var base = new ApplicationContextRunner().withUserConfiguration(WebhookConfig.class)
                .withBean(JdbcTemplate.class, () -> Mockito.mock(JdbcTemplate.class))
                .withBean(com.opeshealth.platform.application.TenantScopedTransactions.class, () -> Mockito.mock(com.opeshealth.platform.application.TenantScopedTransactions.class))
                .withBean(com.opeshealth.platform.application.TenantFeatureFlags.class, () -> Mockito.mock(com.opeshealth.platform.application.TenantFeatureFlags.class));
        base.run(ctx -> assertThat(ctx).doesNotHaveBean(WebhookService.class).doesNotHaveBean(WebhookDeliveryJob.class));
        base.withPropertyValues("opes.api.v1.enabled=true").run(ctx -> assertThat(ctx).hasSingleBean(WebhookService.class).doesNotHaveBean(WebhookDeliveryJob.class).doesNotHaveBean(WebhookDispatcher.class));
        base.withPropertyValues("opes.api.v1.enabled=true", "opes.jobs.webhooks.enabled=false").run(ctx -> assertThat(ctx).doesNotHaveBean(WebhookDeliveryJob.class));
        base.withPropertyValues("opes.api.v1.enabled=true", "opes.jobs.webhooks.enabled=true", "opes.webhooks.worker.tenant-ids=a,b").run(ctx -> assertThat(ctx).hasSingleBean(WebhookDeliveryJob.class));
    }

    @Test
    void withoutAKeyConfiguredSecretsAreNeverStoredInTheClear() {
        var cipher = AesGcmSecretCipher.unconfigured();
        assertThatThrownBy(() -> cipher.encrypt("whsec_x")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AesGcmSecretCipher(Base64.getEncoder().encodeToString(new byte[16]))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theClasspathCatalogueIsTheDocsCatalogue() throws Exception {
        var docs = JSON.readTree(java.nio.file.Files.readString(java.nio.file.Path.of("docs/events/domain-events-v1.json")));
        int n = 0;
        for (JsonNode m : docs.get("modules")) for (JsonNode e : m) { n++; assertThat(WebhookEventCatalogue.fromClasspath().contains(e.get("eventType").asString())).isTrue(); }
        assertThat(WebhookEventCatalogue.fromClasspath().all()).hasSize(n);
    }

    private static WebhookException failure(Runnable r) {
        try { r.run(); } catch (WebhookException e) { return e; }
        throw new AssertionError("expected WebhookException");
    }
}
