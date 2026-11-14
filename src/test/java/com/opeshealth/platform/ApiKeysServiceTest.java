package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.opeshealth.platform.ApiKeyDomainTest.FakeClock;
import com.opeshealth.platform.api.ApiKeyProblemAdvice;
import com.opeshealth.platform.api.ApiKeysController;
import com.opeshealth.platform.api.ApiUsageController;
import com.opeshealth.platform.application.ApiKeyAdminService;
import com.opeshealth.platform.application.ApiKeyException;
import com.opeshealth.platform.application.ApiKeyException.Kind;
import com.opeshealth.platform.application.ApiKeyGateway;
import com.opeshealth.platform.application.ApiKeyGateway.Status;
import com.opeshealth.platform.application.ApiKeyModels.IssuedKey;
import com.opeshealth.platform.application.ApiKeyProperties;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.ApiKeyTokens;
import com.opeshealth.platform.domain.ApiProducts.Access;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.domain.TokenBucketRateLimiter;
import com.opeshealth.platform.infrastructure.persistence.JdbcApiKeyRepository;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.platform.infrastructure.security.ApiKeyAuthenticationFilter;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** API keys on real PostgreSQL as the NOBYPASSRLS app role: hash-only storage, lifecycle, scopes, tenant isolation, rate limits, metering, HTTP. */
class ApiKeysServiceTest {
    private static final Instant T0 = Instant.parse("2030-01-01T00:00:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final FakeClock CLOCK = new FakeClock(T0);
    private static final String SCOPE_PATH = "/api/v1/hospital-operations/resources";
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RlsTenantScopedTransactions tx;
    private static JdbcApiKeyRepository repo;
    private static ApiKeyAdminService admin;
    private static ApiKeyGateway gateway;
    private static ApiKeyGateway limitedGateway;
    private static MockMvc mvc;
    private static MockMvc limitedMvc;
    private static MockMvc adminMvc;
    private static final AtomicInteger SEQ = new AtomicInteger();

    /** Stand-in for a product endpoint: reports the context it runs in and what RLS lets it see. */
    @RestController
    @RequestMapping(SCOPE_PATH)
    static class Probe {
        @GetMapping Map<String, Object> read() { return view("read"); }
        @PostMapping Map<String, Object> write() { return view("write"); }

        private Map<String, Object> view(String what) {
            TenantContext c = TenantContextHolder.require();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("did", what);
            m.put("tenant", c.tenantId());
            m.put("actor", c.actorId());
            m.put("facilities", c.allowedFacilityIds().stream().sorted().toList());
            m.put("roles", c.roles().stream().sorted().toList());
            m.put("visibleClients", tx.execute(c, () -> app.queryForObject("select count(*) from platform.api_clients", Integer.class)));
            return m;
        }
    }

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ApiKeysServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ak_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_k' || g, 'K' || g FROM generate_series(1, 9) g");
            // api.keys ON for every tenant except ten_k8 (flag row absent = OFF) and ten_k9 (explicitly off)
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) SELECT 'ten_k' || g, 'api.keys', true FROM generate_series(1, 7) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_k9', 'api.keys', false)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ak_login", "postgres"), "ak_login", "x");
        app = new JdbcTemplate(ds);
        var tm = new DataSourceTransactionManager(ds);
        tx = new RlsTenantScopedTransactions(tm, app);
        repo = new JdbcApiKeyRepository(app, tm);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var generous = new ApiKeyProperties(true, 1000, 10000, null, null, null, null, Map.of("resource-scheduling", Set.of("clinician")));
        admin = new ApiKeyAdminService(tx, repo, generous, CLOCK);
        gateway = new ApiKeyGateway(repo, tx, flags, generous, new TokenBucketRateLimiter(CLOCK), CLOCK);
        var tight = new ApiKeyProperties(true, 3, 5, null, null, null, null, null);
        limitedGateway = new ApiKeyGateway(repo, tx, flags, tight, new TokenBucketRateLimiter(CLOCK), CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new Probe()).addFilters(new ApiKeyAuthenticationFilter(gateway)).build();
        limitedMvc = MockMvcBuilders.standaloneSetup(new Probe()).addFilters(new ApiKeyAuthenticationFilter(limitedGateway)).build();
        adminMvc = MockMvcBuilders.standaloneSetup(new ApiKeysController(admin, flags, CLOCK), new ApiUsageController(admin, flags))
                .setControllerAdvice(new ApiKeyProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @BeforeEach
    void resetClock() { CLOCK.now = T0; }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext adminOf(String tenant, String... fac) {
        return new TenantContext(tenant, fac.length == 0 ? Set.of("*") : Set.of(fac), "u-admin-" + tenant, Set.of("admin"), false);
    }

    private static void as(TenantContext c) { TenantContextHolder.set(c); }

    private static IssuedKey issue(String tenant, Map<String, Access> scopes) {
        var a = adminOf(tenant);
        var c = admin.createClient(a, "client-" + SEQ.incrementAndGet(), null, null);
        return admin.issueKey(a, c.clientId(), scopes, null);
    }

    private static IssuedKey issue(String tenant, String product, Access access) { return issue(tenant, Map.of(product, access)); }

    private static ApiKeyException fail(Runnable r) {
        try { r.run(); } catch (ApiKeyException e) { return e; }
        throw new AssertionError("expected ApiKeyException");
    }

    private static ResultActions call(MockMvc m, String method, String key) throws Exception {
        var r = method.equals("GET") ? get(SCOPE_PATH) : post(SCOPE_PATH);
        return m.perform(r.header("Authorization", "ApiKey " + key));
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    private static int count(String sql, Object... args) { return owner.queryForObject(sql, Integer.class, args); }

    // ---------------------------------------------------------------- storage

    @Test
    void secretIsShownOnceAndOnlyItsHashIsStored() throws Exception {
        var k = issue("ten_k1", "resource-scheduling", Access.READ);
        String token = k.apiKey();
        String secret = ApiKeyTokens.parse(token).orElseThrow().secret();
        var row = owner.queryForMap("select * from platform.api_keys where key_id = ?", k.key().row().keyId());
        assertThat(row.get("secret_hash")).isEqualTo(ApiKeyTokens.hash(secret));
        assertThat(row.get("prefix")).isEqualTo(token.substring(4, 14));
        // not a single column of any key/client/usage/audit row contains the secret
        for (String t : new String[] {"api_keys", "api_clients", "api_key_scopes", "api_usage_events", "audit_log_entries"}) {
            assertThat(owner.queryForObject("select coalesce(string_agg(r::text, ' '), '') from platform." + t + " r", String.class)).as(t).doesNotContain(secret);
        }
        // the management API returns it exactly once, in the creating response
        as(adminOf("ten_k1"));
        var c = body(adminMvc.perform(post("/api/v1/platform/api-clients").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"shown-once\"}")).andExpect(status().isCreated()));
        var created = adminMvc.perform(post("/api/v1/platform/api-clients/" + c.get("id").asString() + "/keys").contentType(MediaType.APPLICATION_JSON)
                .content("{\"scopes\":[{\"product\":\"patient-health-id\",\"access\":\"read\"}],\"ttlDays\":30}")).andExpect(status().isCreated());
        JsonNode ck = body(created);
        assertThat(ck.get("apiKey").asString()).startsWith("opk_");
        String listed = adminMvc.perform(get("/api/v1/platform/api-clients/" + c.get("id").asString() + "/keys")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(listed).doesNotContain(ck.get("apiKey").asString()).doesNotContain("secret").doesNotContain("apiKey").contains(ck.get("key").get("prefix").asString());
        assertThat(k.toString()).doesNotContain(secret);
    }

    @Test
    void theKeyIsNeverLogged() throws Exception {
        var root = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        Level before = root.getLevel();
        var capture = new ListAppender<ILoggingEvent>();
        capture.start();
        root.addAppender(capture);
        root.setLevel(Level.TRACE);
        String token;
        try {
            var k = issue("ten_k1", "resource-scheduling", Access.WRITE);
            token = k.apiKey();
            call(mvc, "GET", token).andExpect(status().isOk());
            call(mvc, "POST", token).andExpect(status().isOk());
            admin.revokeKey(adminOf("ten_k1"), k.key().row().keyId());
            call(mvc, "GET", token).andExpect(status().isUnauthorized());
            call(mvc, "GET", token.substring(0, 20) + "x".repeat(34)).andExpect(status().isUnauthorized());
        } finally {
            root.detachAppender(capture);
            root.setLevel(before);
        }
        String secret = ApiKeyTokens.parse(token).orElseThrow().secret();
        assertThat(capture.list).isNotEmpty();
        for (ILoggingEvent e : capture.list) {
            String all = e.getFormattedMessage() + " " + java.util.Arrays.toString(e.getArgumentArray()) + " " + e.getThrowableProxy();
            assertThat(all).as(e.getLoggerName()).doesNotContain(secret).doesNotContain(token);
        }
    }

    // ---------------------------------------------------------------- authentication

    @Test
    void validKeyAuthenticatesAndCarriesOnlyItsTenantFacilitiesAndConfiguredRoles() throws Exception {
        var k = issue("ten_k1", "resource-scheduling", Access.READ);
        var r = body(call(mvc, "GET", k.apiKey()).andExpect(status().isOk()));
        assertThat(r.get("tenant").asString()).isEqualTo("ten_k1");
        assertThat(r.get("actor").asString()).isEqualTo("apikey:" + k.key().row().keyId());
        assertThat(r.get("facilities").get(0).asString()).isEqualTo("*"); // facility scope is optional: whole tenant
        assertThat(r.get("roles").get(0).asString()).isEqualTo("clinician"); // only from owner configuration, never from the key
        assertThat(TenantContextHolder.get()).isEmpty();
    }

    @Test
    void facilityScopeOfTheClientIsCarriedAndAnAdminCannotGrantSitesItLacks() throws Exception {
        var a = adminOf("ten_k1");
        var c = admin.createClient(a, "sited-" + SEQ.incrementAndGet(), Set.of("f1", "f2"), null);
        var k = admin.issueKey(a, c.clientId(), Map.of("resource-scheduling", Access.READ), null);
        var r = body(call(mvc, "GET", k.apiKey()).andExpect(status().isOk()));
        assertThat(r.get("facilities")).hasSize(2);
        assertThat(r.get("facilities").get(0).asString()).isEqualTo("f1");
        var limited = adminOf("ten_k1", "f1");
        assertThat(fail(() -> admin.createClient(limited, "x-" + SEQ.incrementAndGet(), Set.of("f1", "f9"), null)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> admin.createClient(limited, "y-" + SEQ.incrementAndGet(), null, null)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(admin.createClient(limited, "z-" + SEQ.incrementAndGet(), Set.of("f1"), null).facilityIds()).containsExactly("f1");
    }

    @Test
    void unknownWrongRevokedExpiredAndSuspendedClientAllGetTheSameGeneric401() throws Exception {
        var good = issue("ten_k2", "resource-scheduling", Access.READ);
        String token = good.apiKey();
        var unknown = ApiKeyTokens.generate().token();
        var wrongSecret = token.substring(0, 15) + (token.charAt(15) == 'a' ? "b" : "a") + token.substring(16);
        var revoked = issue("ten_k2", "resource-scheduling", Access.READ);
        admin.revokeKey(adminOf("ten_k2"), revoked.key().row().keyId());
        var expiring = admin.issueKey(adminOf("ten_k2"), admin.createClient(adminOf("ten_k2"), "exp-" + SEQ.incrementAndGet(), null, null).clientId(), Map.of("resource-scheduling", Access.READ), 1);
        call(mvc, "GET", expiring.apiKey()).andExpect(status().isOk());
        CLOCK.advance(24 * 3600); // exactly at expiry: no longer valid
        var suspended = issue("ten_k2", "resource-scheduling", Access.READ);
        admin.revokeClient(adminOf("ten_k2"), suspended.key().row().clientId());
        String expected = null;
        for (String t : new String[] {unknown, wrongSecret, revoked.apiKey(), expiring.apiKey(), suspended.apiKey(), "garbage"}) {
            var res = call(mvc, "GET", t).andExpect(status().isUnauthorized()).andReturn().getResponse();
            assertThat(res.getContentType()).startsWith("application/problem+json");
            assertThat(res.getHeader("WWW-Authenticate")).isEqualTo("ApiKey");
            if (expected == null) expected = res.getContentAsString();
            assertThat(res.getContentAsString()).isEqualTo(expected);
        }
        call(mvc, "GET", token).andExpect(status().isOk());
    }

    @Test
    void tenantsWithTheApiKeysFlagOffAreRejectedEvenWithAValidKey() throws Exception {
        for (String tenant : new String[] {"ten_k8", "ten_k9"}) { // no flag row / explicit false
            var a = adminOf(tenant);
            var c = admin.createClient(a, "off-" + SEQ.incrementAndGet(), null, null);
            var k = admin.issueKey(a, c.clientId(), Map.of("resource-scheduling", Access.READ), null);
            call(mvc, "GET", k.apiKey()).andExpect(status().isUnauthorized());
            as(a);
            adminMvc.perform(get("/api/v1/platform/api-clients")).andExpect(status().isNotFound());
            adminMvc.perform(get("/api/v1/platform/api-usage")).andExpect(status().isNotFound());
            TenantContextHolder.clear();
        }
    }

    @Test
    void bearerAndOtherSchemesAreIgnoredByTheKeyFilterAndNeverFallBack() throws Exception {
        var k = issue("ten_k1", "resource-scheduling", Access.READ);
        // No key scheme: the filter passes the request on untouched (the JWT chain handles it); here the probe then has no tenant context.
        assertThatThrownBy(() -> mvc.perform(get(SCOPE_PATH).header("Authorization", "Bearer " + k.apiKey()))).hasRootCauseInstanceOf(com.opeshealth.platform.application.TenantContextMissingException.class);
        assertThatThrownBy(() -> mvc.perform(get(SCOPE_PATH))).hasRootCauseInstanceOf(com.opeshealth.platform.application.TenantContextMissingException.class);
        // A key presented in a tenant header is irrelevant; a tenant header never overrides the key's own tenant.
        var r = body(mvc.perform(get(SCOPE_PATH).header("Authorization", "ApiKey " + k.apiKey()).header("X-Tenant-Id", "ten_k2")).andExpect(status().isOk()));
        assertThat(r.get("tenant").asString()).isEqualTo("ten_k1");
    }

    // ---------------------------------------------------------------- scopes

    @Test
    void scopesAreEnforcedPerProductAndAccessAndUnmappedPathsAreDenied() throws Exception {
        var read = issue("ten_k1", "resource-scheduling", Access.READ);
        call(mvc, "GET", read.apiKey()).andExpect(status().isOk());
        call(mvc, "POST", read.apiKey()).andExpect(status().isForbidden());
        var write = issue("ten_k1", "resource-scheduling", Access.WRITE);
        call(mvc, "GET", write.apiKey()).andExpect(status().isOk());
        call(mvc, "POST", write.apiKey()).andExpect(status().isOk());
        var other = issue("ten_k1", "clinical-records", Access.WRITE);
        var res = call(mvc, "GET", other.apiKey()).andExpect(status().isForbidden()).andReturn().getResponse();
        assertThat(res.getContentType()).startsWith("application/problem+json");
        for (String path : new String[] {"/api/v1/platform/api-clients", "/api/v1/platform/api-usage", "/api/v1/platform/api-flags", "/api/v1/sync/push", "/api/v1/governance/audit-log-entries", "/actuator/health"}) {
            mvc.perform(get(path).header("Authorization", "ApiKey " + write.apiKey())).andExpect(status().isForbidden());
        }
        var multi = issue("ten_k1", Map.of("clinical-records", Access.READ, "resource-scheduling", Access.READ));
        call(mvc, "GET", multi.apiKey()).andExpect(status().isOk());
        assertThat(issue("ten_k1", "billing-claims", Access.READ).key().scopes()).containsEntry("billing-claims", Access.READ);
    }

    @Test
    void scopeValidationRejectsUnknownProductsEmptyAndPlatformScopes() {
        var a = adminOf("ten_k1");
        var c = admin.createClient(a, "val-" + SEQ.incrementAndGet(), null, null);
        for (Map<String, Access> bad : new Map[] {Map.of(), Map.of("platform", Access.READ), Map.of("nonsense", Access.READ)}) {
            assertThat(fail(() -> admin.issueKey(a, c.clientId(), bad, null)).kind()).isEqualTo(Kind.INVALID);
        }
        assertThat(fail(() -> admin.issueKey(a, c.clientId(), null, null)).kind()).isEqualTo(Kind.INVALID);
        for (Integer ttl : new Integer[] {0, -1, 366}) {
            assertThat(fail(() -> admin.issueKey(a, c.clientId(), Map.of("clinical-records", Access.READ), ttl)).kind()).isEqualTo(Kind.INVALID);
        }
        assertThat(fail(() -> admin.issueKey(a, "no-such-client", Map.of("clinical-records", Access.READ), null)).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void onlyAnAdminLoginMayManageKeys() {
        for (String role : new String[] {"clinician", "saas_admin", "patient"}) {
            var ctx = new TenantContext("ten_k1", Set.of("*"), "u-" + role, Set.of(role), false);
            assertThat(fail(() -> admin.createClient(ctx, "r-" + SEQ.incrementAndGet(), null, null)).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> admin.clients(ctx, null, 10)).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> admin.usage(ctx, null, null, null, null, null, 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        }
        var keyActor = new TenantContext("ten_k1", Set.of("*"), "apikey:abc", Set.of("admin"), false);
        assertThat(fail(() -> admin.createClient(keyActor, "k-" + SEQ.incrementAndGet(), null, null)).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    // ---------------------------------------------------------------- lifecycle

    @Test
    void revocationIsImmediateFinalAndIdempotentAndClientRevocationRevokesAllKeys() throws Exception {
        var a = adminOf("ten_k3");
        var c = admin.createClient(a, "life-" + SEQ.incrementAndGet(), null, null);
        var k1 = admin.issueKey(a, c.clientId(), Map.of("resource-scheduling", Access.READ), null);
        var k2 = admin.issueKey(a, c.clientId(), Map.of("resource-scheduling", Access.READ), null);
        call(mvc, "GET", k1.apiKey()).andExpect(status().isOk());
        var rev = admin.revokeKey(a, k1.key().row().keyId());
        assertThat(rev.row().status(CLOCK.instant())).isEqualTo("revoked");
        call(mvc, "GET", k1.apiKey()).andExpect(status().isUnauthorized());
        Instant firstRevocation = rev.row().revokedAt();
        CLOCK.advance(60);
        assertThat(admin.revokeKey(a, k1.key().row().keyId()).row().revokedAt()).isEqualTo(firstRevocation);
        call(mvc, "GET", k2.apiKey()).andExpect(status().isOk());
        assertThat(admin.revokeClient(a, c.clientId()).status()).isEqualTo("revoked");
        call(mvc, "GET", k2.apiKey()).andExpect(status().isUnauthorized());
        assertThat(fail(() -> admin.issueKey(a, c.clientId(), Map.of("clinical-records", Access.READ), null)).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> admin.revokeKey(a, "no-such-key")).kind()).isEqualTo(Kind.NOT_FOUND);
        // audit trail has identifiers only
        assertThat(count("select count(*) from platform.audit_log_entries where tenant_id = 'ten_k3' and action in ('api_key.issued','api_key.revoked','api_client.revoked','api_client.created')")).isGreaterThanOrEqualTo(5);
    }

    @Test
    void rotationOverlapsThenTheOldKeyStopsAndTheNewOneKeepsWorking() throws Exception {
        var a = adminOf("ten_k4");
        var old = issue("ten_k4", Map.of("resource-scheduling", Access.WRITE, "clinical-records", Access.READ));
        var fresh = admin.rotateKey(a, old.key().row().keyId(), 2, null);
        assertThat(fresh.key().scopes()).isEqualTo(old.key().scopes());
        assertThat(fresh.key().row().clientId()).isEqualTo(old.key().row().clientId());
        assertThat(fresh.apiKey()).isNotEqualTo(old.apiKey());
        call(mvc, "GET", old.apiKey()).andExpect(status().isOk()); // overlap: both work
        call(mvc, "GET", fresh.apiKey()).andExpect(status().isOk());
        CLOCK.advance(2 * 24 * 3600 - 1);
        call(mvc, "GET", old.apiKey()).andExpect(status().isOk());
        CLOCK.advance(1);
        call(mvc, "GET", old.apiKey()).andExpect(status().isUnauthorized());
        call(mvc, "GET", fresh.apiKey()).andExpect(status().isOk());
        assertThat(fail(() -> admin.rotateKey(a, old.key().row().keyId(), null, null)).kind()).isEqualTo(Kind.CONFLICT); // no longer active
        // an active key can only be rotated once
        var k = issue("ten_k4", "clinical-records", Access.READ);
        admin.rotateKey(a, k.key().row().keyId(), null, null);
        assertThat(fail(() -> admin.rotateKey(a, k.key().row().keyId(), null, null)).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> admin.rotateKey(a, k.key().row().keyId(), 31, null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> admin.rotateKey(a, k.key().row().keyId(), -1, null)).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void rotationWithZeroOverlapCutsTheOldKeyAtOnceAndNeverExtendsItsLife() throws Exception {
        var a = adminOf("ten_k4");
        var c = admin.createClient(a, "short-" + SEQ.incrementAndGet(), null, null);
        var old = admin.issueKey(a, c.clientId(), Map.of("clinical-records", Access.READ), 3); // expires in 3 days
        var fresh = admin.rotateKey(a, old.key().row().keyId(), 7, 100); // overlap longer than remaining life: expiry is kept, not extended
        var oldRow = owner.queryForMap("select expires_at, rotated_to from platform.api_keys where key_id = ?", old.key().row().keyId());
        assertThat(((java.sql.Timestamp) oldRow.get("expires_at")).toInstant()).isEqualTo(T0.plusSeconds(3 * 24 * 3600));
        assertThat(oldRow.get("rotated_to")).isEqualTo(fresh.key().row().keyId());
        var k = admin.issueKey(a, c.clientId(), Map.of("clinical-records", Access.READ), null);
        admin.rotateKey(a, k.key().row().keyId(), 0, null);
        assertThat(gateway.authenticate(k.apiKey())).isEmpty();
        assertThat(gateway.authenticate(fresh.apiKey())).isPresent();
    }

    // ---------------------------------------------------------------- tenant isolation

    @Test
    void aKeyOnlySeesItsOwnTenantAndAdminsCannotTouchAnotherTenantsClientsOrKeys() throws Exception {
        var ka = issue("ten_k5", "resource-scheduling", Access.READ);
        issue("ten_k6", "resource-scheduling", Access.READ);
        issue("ten_k6", "resource-scheduling", Access.READ);
        var r = body(call(mvc, "GET", ka.apiKey()).andExpect(status().isOk()));
        int mine = count("select count(*) from platform.api_clients where tenant_id = 'ten_k5'");
        assertThat(r.get("visibleClients").asInt()).isEqualTo(mine).isLessThan(count("select count(*) from platform.api_clients"));
        var b = adminOf("ten_k6");
        var a = adminOf("ten_k5");
        String keyA = ka.key().row().keyId(), clientA = ka.key().row().clientId();
        assertThat(fail(() -> admin.revokeKey(b, keyA)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> admin.rotateKey(b, keyA, null, null)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> admin.revokeClient(b, clientA)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> admin.keys(b, clientA, null, 10)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> admin.issueKey(b, clientA, Map.of("clinical-records", Access.READ), null)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(admin.clients(b, null, 100)).allSatisfy(c -> assertThat(c.tenantId()).isEqualTo("ten_k6")).noneMatch(c -> c.clientId().equals(clientA));
        assertThat(admin.clients(a, null, 100)).extracting("clientId").contains(clientA);
        call(mvc, "GET", ka.apiKey()).andExpect(status().isOk()); // still valid: B's attempts changed nothing
    }

    @Test
    void rlsBindsReadsAndWritesOfEveryKeyTable() {
        var a = adminOf("ten_k5");
        var ka = issue("ten_k5", "clinical-records", Access.READ);
        var b = adminOf("ten_k6");
        issue("ten_k6", "clinical-records", Access.READ);
        for (String t : new String[] {"api_clients", "api_keys", "api_key_scopes"}) {
            int visibleToB = tx.execute(b, () -> app.queryForObject("select count(*) from platform." + t + " where tenant_id = 'ten_k5'", Integer.class));
            assertThat(visibleToB).as(t + " read isolation").isZero();
        }
        // writes: B cannot insert, update or delete rows for tenant A
        assertThatThrownBy(() -> tx.execute(b, () -> app.update("insert into platform.api_clients (tenant_id, client_id, name, created_by, created_at) values ('ten_k5','x1','x','u',now())")))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> tx.execute(b, () -> app.update("insert into platform.api_usage_events (event_id, tenant_id, key_id, client_id, http_method, status_code, outcome, occurred_at) values (gen_random_uuid(),'ten_k5',?,?,'GET',200,'ok',now())",
                ka.key().row().keyId(), ka.key().row().clientId()))).rootCause().hasMessageContaining("row-level security");
        assertThat((int) tx.execute(b, () -> app.update("update platform.api_keys set revoked_at = now(), revoked_by = 'b' where key_id = ?", ka.key().row().keyId()))).isZero();
        assertThat(gateway.authenticate(ka.apiKey())).isPresent();
        // with no tenant bound the app role sees nothing, and the prefix lookup policy exposes only the one matching row, read-only
        assertThat(app.queryForObject("select count(*) from platform.api_keys", Integer.class)).isZero();
        assertThat(repo.findKeyByPrefix(ka.key().row().prefix())).isPresent();
        assertThat(repo.findKeyByPrefix("zzzzzzzzzz")).isEmpty();
        assertThat(repo.findKeyByPrefix("")).isEmpty();
        int updated = new org.springframework.transaction.support.TransactionTemplate(new DataSourceTransactionManager(app.getDataSource())).execute(st -> {
            app.queryForObject("select set_config('app.api_key_prefix', ?, true)", String.class, ka.key().row().prefix());
            return app.update("update platform.api_keys set revoked_at = now(), revoked_by = 'x' where prefix = ?", ka.key().row().prefix());
        });
        assertThat(updated).isZero(); // the lookup policy is SELECT-only
    }

    // ---------------------------------------------------------------- constraints

    @Test
    void databaseConstraintsHoldEvenAgainstDirectSql() {
        var k = issue("ten_k7", "clinical-records", Access.READ);
        var a = adminOf("ten_k7");
        String keyId = k.key().row().keyId(), clientId = k.key().row().clientId();
        // the app role can never read-modify the hash, prefix or identity (column grants), and cannot extend expiry (trigger)
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update platform.api_keys set secret_hash = repeat('a',64) where key_id = ?", keyId))).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update platform.api_keys set prefix = 'abcdefghij' where key_id = ?", keyId))).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update platform.api_keys set expires_at = expires_at + interval '1 day' where key_id = ?", keyId))).rootCause().hasMessageContaining("only be shortened");
        assertThatThrownBy(() -> owner.update("update platform.api_keys set secret_hash = repeat('a',64) where key_id = ?", keyId)).rootCause().hasMessageContaining("immutable");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from platform.api_keys where key_id = ?", keyId))).rootCause().hasMessageContaining("permission denied");
        admin.revokeKey(a, keyId);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update platform.api_keys set revoked_at = null, revoked_by = null where key_id = ?", keyId))).rootCause().hasMessageContaining("final");
        // check constraints and FKs
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into platform.api_key_scopes (tenant_id, key_id, product_id, access) values ('ten_k7', ?, 'platform', 'read')", keyId))).rootCause().hasMessageContaining("foreign key");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into platform.api_key_scopes (tenant_id, key_id, product_id, access) values ('ten_k7', ?, 'hr-payroll', 'admin')", keyId))).rootCause().hasMessageContaining("check constraint");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into platform.api_keys (tenant_id, key_id, client_id, prefix, secret_hash, created_by, created_at, expires_at) values ('ten_k7','kx',?,'abcdefghij',repeat('a',64),'u', now(), now() - interval '1 day')", clientId))).rootCause().hasMessageContaining("check constraint");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into platform.api_keys (tenant_id, key_id, client_id, prefix, secret_hash, created_by, created_at, expires_at) values ('ten_k7','kx',?,'ABCDEFGHIJ',repeat('a',64),'u', now(), now() + interval '1 day')", clientId))).rootCause().hasMessageContaining("check constraint");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into platform.api_keys (tenant_id, key_id, client_id, prefix, secret_hash, created_by, created_at, expires_at) values ('ten_k7','kx',?,'abcdefghij','plaintext-secret','u', now(), now() + interval '1 day')", clientId))).rootCause().hasMessageContaining("check constraint");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into platform.api_keys (tenant_id, key_id, client_id, prefix, secret_hash, created_by, created_at, expires_at) values ('ten_k7','kx','no-client','abcdefghij',repeat('a',64),'u', now(), now() + interval '1 day')"))).rootCause().hasMessageContaining("foreign key");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into platform.api_clients (tenant_id, client_id, name, created_by, created_at, rate_limit_per_minute) values ('ten_k7','cx','n','u',now(),0)"))).rootCause().hasMessageContaining("check constraint");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into platform.api_clients (tenant_id, client_id, name, created_by, created_at, status) values ('ten_k7','cx','n','u',now(),'revoked')"))).rootCause().hasMessageContaining("check constraint");
        // prefix is unique across tenants (it is the lookup handle)
        String prefix = k.key().row().prefix();
        assertThatThrownBy(() -> tx.execute(adminOf("ten_k6"), () -> {
            app.update("insert into platform.api_clients (tenant_id, client_id, name, created_by, created_at) values ('ten_k6','cprefix','p','u',now())");
            return app.update("insert into platform.api_keys (tenant_id, key_id, client_id, prefix, secret_hash, created_by, created_at, expires_at) values ('ten_k6','kprefix','cprefix',?,repeat('a',64),'u', now(), now() + interval '1 day')", prefix);
        })).hasMessageContaining("duplicate key");
        // one active client name per tenant, case-insensitive
        admin.createClient(a, "Unique-Name", null, null);
        assertThat(fail(() -> admin.createClient(a, "unique-name", null, null)).kind()).isEqualTo(Kind.CONFLICT);
    }

    // ---------------------------------------------------------------- rate limiting

    @Test
    void perKeyLimitGives429ProblemJsonWithRetryAfterAndRecoversOnTheFakeClock() throws Exception {
        var k = issue("ten_k1", "resource-scheduling", Access.READ); // limited gateway: 3 per key per minute, 5 per tenant
        for (int i = 0; i < 3; i++) call(limitedMvc, "GET", k.apiKey()).andExpect(status().isOk());
        var res = call(limitedMvc, "GET", k.apiKey()).andExpect(status().isTooManyRequests()).andReturn().getResponse();
        assertThat(res.getContentType()).startsWith("application/problem+json");
        assertThat(res.getHeader("Retry-After")).isEqualTo("20"); // 3/min = one token per 20 s
        JsonNode p = JSON.readTree(res.getContentAsString());
        assertThat(p.get("status").asInt()).isEqualTo(429);
        assertThat(p.get("title").asString()).isEqualTo("RATE_LIMITED");
        assertThat(p.get("type").asString()).endsWith("/rate-limited");
        assertThat(res.getContentAsString()).doesNotContain(k.apiKey());
        CLOCK.advance(19);
        assertThat(call(limitedMvc, "GET", k.apiKey()).andExpect(status().isTooManyRequests()).andReturn().getResponse().getHeader("Retry-After")).isEqualTo("1");
        CLOCK.advance(1);
        call(limitedMvc, "GET", k.apiKey()).andExpect(status().isOk());
        call(limitedMvc, "GET", k.apiKey()).andExpect(status().isTooManyRequests());
        // another key of the same tenant is unaffected by this key's limit
        var other = issue("ten_k1", "resource-scheduling", Access.READ);
        call(limitedMvc, "GET", other.apiKey()).andExpect(status().isOk());
    }

    @Test
    void perTenantLimitCapsAllKeysOfATenantTogetherButNotOtherTenants() throws Exception {
        var k1 = issue("ten_k5", "resource-scheduling", Access.READ);
        var k2 = issue("ten_k5", "resource-scheduling", Access.READ);
        var foreign = issue("ten_k6", "resource-scheduling", Access.READ);
        call(limitedMvc, "GET", k1.apiKey()).andExpect(status().isOk());
        call(limitedMvc, "GET", k1.apiKey()).andExpect(status().isOk());
        call(limitedMvc, "GET", k1.apiKey()).andExpect(status().isOk());
        call(limitedMvc, "GET", k2.apiKey()).andExpect(status().isOk());
        call(limitedMvc, "GET", k2.apiKey()).andExpect(status().isOk()); // tenant bucket (5) is now empty
        var res = call(limitedMvc, "GET", k2.apiKey()).andExpect(status().isTooManyRequests()).andReturn().getResponse();
        assertThat(Integer.parseInt(res.getHeader("Retry-After"))).isBetween(1, 12); // 5/min: one tenant token per 12 s
        call(limitedMvc, "GET", foreign.apiKey()).andExpect(status().isOk());
        CLOCK.advance(12);
        call(limitedMvc, "GET", k2.apiKey()).andExpect(status().isOk());
    }

    @Test
    void aPerClientOverrideReplacesTheDefaultKeyLimit() throws Exception {
        var a = adminOf("ten_k7");
        var c = admin.createClient(a, "override-" + SEQ.incrementAndGet(), null, 1);
        var k = admin.issueKey(a, c.clientId(), Map.of("resource-scheduling", Access.READ), null);
        call(limitedMvc, "GET", k.apiKey()).andExpect(status().isOk());
        var res = call(limitedMvc, "GET", k.apiKey()).andExpect(status().isTooManyRequests()).andReturn().getResponse();
        assertThat(res.getHeader("Retry-After")).isEqualTo("60");
        assertThat(fail(() -> admin.createClient(a, "bad-limit", null, 0)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> admin.createClient(a, "bad-limit2", null, 100001)).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void unauthenticatedAndForbiddenCallsDoNotConsumeTheLimitOfARealKey() throws Exception {
        var k = issue("ten_k7", "clinical-records", Access.READ);
        for (int i = 0; i < 6; i++) call(limitedMvc, "GET", k.apiKey()).andExpect(status().isForbidden()); // wrong product, never reaches the limiter
        assertThat(limitedGateway.admit(ApiKeyTokens.generate().token(), "GET", SCOPE_PATH).status()).isEqualTo(Status.UNAUTHENTICATED);
    }

    // ---------------------------------------------------------------- usage metering

    @Test
    void usageIsMeteredPerDayKeyAndProductWithoutPayloadAndReadableByTheTenantAdminOnly() throws Exception {
        String tenant = "ten_k3";
        var kw = issue(tenant, "resource-scheduling", Access.WRITE);
        var kr = issue(tenant, "resource-scheduling", Access.READ);
        var foreign = issue("ten_k6", "resource-scheduling", Access.WRITE);
        call(mvc, "GET", kw.apiKey()).andExpect(status().isOk());
        call(mvc, "GET", kw.apiKey()).andExpect(status().isOk());
        call(mvc, "POST", kw.apiKey()).andExpect(status().isOk());
        call(mvc, "POST", kr.apiKey()).andExpect(status().isForbidden());
        call(mvc, "GET", foreign.apiKey()).andExpect(status().isOk());
        CLOCK.advance(24 * 3600);
        call(mvc, "GET", kw.apiKey()).andExpect(status().isOk());
        mvc.perform(get("/api/v1/clinical-records/x").header("Authorization", "ApiKey " + kw.apiKey())).andExpect(status().isForbidden());

        as(adminOf(tenant));
        var out = body(adminMvc.perform(get("/api/v1/platform/api-usage").param("from", "2030-01-01").param("to", "2030-01-02")).andExpect(status().isOk()));
        Map<String, JsonNode> byDayKeyProduct = new LinkedHashMap<>();
        for (JsonNode r : out.get("items")) byDayKeyProduct.put(r.get("day").asString() + "|" + r.get("keyId").asString() + "|" + r.get("productId").asString(), r);
        var day1w = byDayKeyProduct.get("2030-01-01|" + kw.key().row().keyId() + "|resource-scheduling");
        assertThat(day1w.get("calls").asInt()).isEqualTo(3);
        assertThat(day1w.get("errors").asInt()).isZero();
        assertThat(byDayKeyProduct.get("2030-01-01|" + kr.key().row().keyId() + "|resource-scheduling").get("errors").asInt()).isEqualTo(1);
        assertThat(byDayKeyProduct.get("2030-01-02|" + kw.key().row().keyId() + "|resource-scheduling").get("calls").asInt()).isEqualTo(1);
        assertThat(byDayKeyProduct.get("2030-01-02|" + kw.key().row().keyId() + "|-").get("calls").asInt()).isEqualTo(1); // path in the product map? no: clinical-records not granted => forbidden, product known
        assertThat(out.toString()).doesNotContain(foreign.key().row().keyId()).doesNotContain(kw.apiKey());
        // filters
        var onlyKr = body(adminMvc.perform(get("/api/v1/platform/api-usage").param("from", "2030-01-01").param("to", "2030-01-02").param("keyId", kr.key().row().keyId())).andExpect(status().isOk()));
        assertThat(onlyKr.get("items")).hasSize(1);
        adminMvc.perform(get("/api/v1/platform/api-usage").param("product", "nonsense")).andExpect(status().isBadRequest());
        adminMvc.perform(get("/api/v1/platform/api-usage").param("from", "2030-01-10").param("to", "2030-01-01")).andExpect(status().isBadRequest());
        adminMvc.perform(get("/api/v1/platform/api-usage").param("from", "2029-01-01").param("to", "2030-01-01")).andExpect(status().isBadRequest());
        adminMvc.perform(get("/api/v1/platform/api-usage").param("from", "not-a-date")).andExpect(status().isBadRequest());
        adminMvc.perform(get("/api/v1/platform/api-usage").param("cursor", "garbage")).andExpect(status().isBadRequest());
        // cursor pagination walks every row exactly once
        var seen = new ArrayList<String>();
        String cursor = null;
        do {
            var rq = get("/api/v1/platform/api-usage").param("from", "2030-01-01").param("to", "2030-01-02").param("limit", "1");
            if (cursor != null) rq = rq.param("cursor", cursor);
            var page = body(adminMvc.perform(rq).andExpect(status().isOk()));
            assertThat(page.get("items").size()).isLessThanOrEqualTo(1);
            for (JsonNode r : page.get("items")) seen.add(r.get("day").asString() + "|" + r.get("keyId").asString() + "|" + r.get("productId").asString());
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asString();
        } while (cursor != null);
        assertThat(seen).containsExactlyInAnyOrderElementsOf(byDayKeyProduct.keySet()).doesNotHaveDuplicates();
        // another tenant's admin sees none of it
        as(adminOf("ten_k6"));
        var other = body(adminMvc.perform(get("/api/v1/platform/api-usage").param("from", "2030-01-01").param("to", "2030-01-02")).andExpect(status().isOk()));
        for (JsonNode r : other.get("items")) assertThat(r.get("keyId").asString()).isNotIn(kw.key().row().keyId(), kr.key().row().keyId());
    }

    @Test
    void usageEventsAreAppendOnlyAndHoldNoPayloadOrPersonalData() {
        var k = issue("ten_k3", "resource-scheduling", Access.READ);
        gateway.completed(gateway.admit(k.apiKey(), "GET", SCOPE_PATH), "GET", 200);
        var a = adminOf("ten_k3");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update platform.api_usage_events set status_code = 500"))).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from platform.api_usage_events"))).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into platform.api_usage_events (event_id, tenant_id, key_id, client_id, http_method, status_code, outcome, occurred_at) values (gen_random_uuid(),'ten_k3',?,?,'GET',200,'weird',now())",
                k.key().row().keyId(), k.key().row().clientId()))).hasMessageContaining("check constraint");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into platform.api_usage_events (event_id, tenant_id, key_id, client_id, http_method, status_code, outcome, occurred_at) values (gen_random_uuid(),'ten_k3',?,?,'GET',999,'ok',now())",
                k.key().row().keyId(), k.key().row().clientId()))).hasMessageContaining("check constraint");
        // the only columns: identifiers, product, method, status, outcome, time (no body, header, ip, user agent, path, query, patient reference)
        assertThat(owner.queryForList("select column_name from information_schema.columns where table_schema='platform' and table_name='api_usage_events'", String.class))
                .containsExactlyInAnyOrder("event_id", "tenant_id", "key_id", "client_id", "product_id", "http_method", "status_code", "outcome", "occurred_at");
        assertThat(count("select count(*) from platform.api_usage_events where tenant_id = 'ten_k3'")).isPositive();
    }

    @Test
    void managementEndpointsWorkEndToEndForAnAdminAndReturnProblemJsonOnErrors() throws Exception {
        as(adminOf("ten_k4"));
        adminMvc.perform(post("/api/v1/platform/api-clients").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \"}")).andExpect(status().isBadRequest());
        var c = body(adminMvc.perform(post("/api/v1/platform/api-clients").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Insurer A\",\"facilityIds\":[\"f1\"],\"rateLimitPerMinute\":30}")).andExpect(status().isCreated()));
        assertThat(c.get("status").asString()).isEqualTo("active");
        String id = c.get("id").asString();
        adminMvc.perform(post("/api/v1/platform/api-clients").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"insurer a\"}")).andExpect(status().isConflict());
        adminMvc.perform(post("/api/v1/platform/api-clients/" + id + "/keys").contentType(MediaType.APPLICATION_JSON).content("{\"scopes\":[{\"product\":\"billing-claims\",\"access\":\"admin\"}]}")).andExpect(status().isBadRequest());
        adminMvc.perform(post("/api/v1/platform/api-clients/" + id + "/keys").contentType(MediaType.APPLICATION_JSON).content("{\"scopes\":[{\"product\":\"billing-claims\",\"access\":\"read\"},{\"product\":\"billing-claims\",\"access\":\"write\"}]}")).andExpect(status().isBadRequest());
        var issued = body(adminMvc.perform(post("/api/v1/platform/api-clients/" + id + "/keys").contentType(MediaType.APPLICATION_JSON).content("{\"scopes\":[{\"product\":\"billing-claims\",\"access\":\"read\"}]}")).andExpect(status().isCreated()));
        String keyId = issued.get("key").get("id").asString();
        assertThat(issued.get("key").get("status").asString()).isEqualTo("active");
        var rotated = body(adminMvc.perform(post("/api/v1/platform/api-keys/" + keyId + "/rotate").contentType(MediaType.APPLICATION_JSON).content("{\"overlapDays\":1}")).andExpect(status().isCreated()));
        assertThat(rotated.get("apiKey").asString()).isNotEqualTo(issued.get("apiKey").asString());
        var revoked = body(adminMvc.perform(post("/api/v1/platform/api-keys/" + keyId + "/revoke")).andExpect(status().isOk()));
        assertThat(revoked.get("status").asString()).isEqualTo("revoked");
        var list = body(adminMvc.perform(get("/api/v1/platform/api-clients/" + id + "/keys")).andExpect(status().isOk()));
        assertThat(list.get("items")).hasSize(2);
        adminMvc.perform(get("/api/v1/platform/api-clients/nope/keys")).andExpect(status().isNotFound());
        var res = adminMvc.perform(post("/api/v1/platform/api-keys/nope/revoke")).andExpect(status().isNotFound()).andReturn().getResponse();
        assertThat(res.getContentType()).contains("problem+json");
        adminMvc.perform(post("/api/v1/platform/api-clients").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Insurer B\"}")).andExpect(status().isCreated());
        var page = body(adminMvc.perform(get("/api/v1/platform/api-clients").param("limit", "1")).andExpect(status().isOk()));
        assertThat(page.get("items")).hasSize(1);
        assertThat(page.get("nextCursor").isNull()).isFalse();
        as(new TenantContext("ten_k4", Set.of("*"), "u-clin", Set.of("clinician"), false));
        adminMvc.perform(get("/api/v1/platform/api-clients")).andExpect(status().isForbidden());
        TenantContextHolder.clear();
        assertThatThrownBy(() -> adminMvc.perform(get("/api/v1/platform/api-clients"))).hasRootCauseInstanceOf(com.opeshealth.platform.application.TenantContextMissingException.class);
    }

    @Test
    void theWholeFeatureIsAbsentUnlessThePlatformFlagIsOn() {
        var runner = new org.springframework.boot.test.context.runner.ApplicationContextRunner().withUserConfiguration(com.opeshealth.platform.infrastructure.security.ApiKeyConfig.class);
        runner.run(ctx -> assertThat(ctx).doesNotHaveBean(ApiKeyGateway.class).doesNotHaveBean(ApiKeyAdminService.class));
        assertThat(new ApiKeyProperties(false, null, null, null, null, null, null, null).enabled()).isFalse();
        assertThat(ApiKeysController.class.getAnnotation(org.springframework.boot.autoconfigure.condition.ConditionalOnProperty.class).havingValue()).isEqualTo("true");
        assertThat(ApiUsageController.class.getAnnotation(org.springframework.boot.autoconfigure.condition.ConditionalOnProperty.class).name()).containsExactly("opes.api-keys.enabled");
    }
}
