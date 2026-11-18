package com.opeshealth.analytics_ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.analytics_ai.api.AiProblemAdvice;
import com.opeshealth.analytics_ai.api.AiServicesController;
import com.opeshealth.analytics_ai.api.AiSuggestionsController;
import com.opeshealth.analytics_ai.application.AiGovernanceService;
import com.opeshealth.analytics_ai.application.AiNotConfiguredException;
import com.opeshealth.analytics_ai.application.AiPorts.AiModelPort;
import com.opeshealth.analytics_ai.application.AiSuggestionService;
import com.opeshealth.analytics_ai.infrastructure.JdbcAiGovernanceStore;
import com.opeshealth.analytics_ai.infrastructure.JdbcAiSuggestionStore;
import com.opeshealth.analytics_ai.infrastructure.MockAiModelAdapter;
import com.opeshealth.analytics_ai.infrastructure.ProviderAiModelAdapter;
import com.opeshealth.platform.api.ProblemAdvice;
import com.opeshealth.platform.application.SecretReferences;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.sun.net.httpserver.HttpServer;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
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

/** Module 84 inference path: flag, terms, model configured, scrub-before-call, pending review until a clinician decides. Synthetic data only. */
class AiSuggestionsTest {
    private static EmbeddedPostgres pg;
    private static MockMvc mvc, mvcNoModel;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> PROMPTS = new ArrayList<>();
    private static final String B = "/api/v1/analytics-ai/ai-services";
    private static int n;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations("classpath:db/migration/platform", "classpath:db/migration/analytics_ai").load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE aisg_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name, ai_enabled) VALUES ('ten_a1','A1',true), ('ten_a2','A2',false), ('ten_a3','A3',true)");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_a1','api.ai_services',true), ('ten_a2','api.ai_services',true)");   // ten_a3: flag OFF
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("aisg_login", "postgres"), "aisg_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        AiModelPort recording = (m, p) -> { PROMPTS.add(p); return new MockAiModelAdapter().complete(m, p) + " contact 677 12 34 56"; };
        var gov = new AiGovernanceService(flags, tx, new JdbcAiGovernanceStore(app), (ctx, f, a, e, d) -> { });
        var svc = new AiSuggestionService(flags, tx, new JdbcAiSuggestionStore(app), recording, (ctx, f, a, e, d) -> { }, "synthetic-model", "mock");
        var none = new AiSuggestionService(flags, tx, new JdbcAiSuggestionStore(app), recording, (ctx, f, a, e, d) -> { }, "", "none");
        mvc = MockMvcBuilders.standaloneSetup(new AiSuggestionsController(svc), new AiServicesController(gov)).setControllerAdvice(new ProblemAdvice(), new AiProblemAdvice()).build();
        mvcNoModel = MockMvcBuilders.standaloneSetup(new AiSuggestionsController(none)).setControllerAdvice(new ProblemAdvice(), new AiProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static void as(String tenant, String role) { TenantContextHolder.set(new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false)); }

    private static final String TEXT = "{\"purpose\":\"discharge-summary-draft\",\"text\":\"Patient Mme Synthetique seen 2026-10-01, phone 677 12 34 56, fever for 3 days.\"}";

    @Test
    void flagTermsAndModelGateEveryCallBeforeAnyInference() throws Exception {
        PROMPTS.clear();
        as("ten_a3", "nurse");
        mvc.perform(post(B + "/suggestions").header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isNotFound());   // flag OFF
        as("ten_a1", "nurse");
        mvc.perform(post(B + "/suggestions").header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isForbidden());   // role first
        as("ten_a1", "clinician");
        mvc.perform(post(B + "/suggestions").header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isBadRequest());
        as("ten_a2", "clinician");
        mvc.perform(post(B + "/suggestions").header("Idempotency-Key", "k2").contentType("application/json").content(TEXT)).andExpect(status().isForbidden());   // AI terms not signed
        mvcNoModel.perform(post(B + "/suggestions").header("Idempotency-Key", "k3").contentType("application/json").content(TEXT)).andExpect(status().isForbidden());
        as("ten_a1", "clinician");
        mvcNoModel.perform(post(B + "/suggestions").header("Idempotency-Key", "k4").contentType("application/json").content(TEXT)).andExpect(status().isServiceUnavailable());   // no model configured
        assertThat(PROMPTS).isEmpty();
    }

    @Test
    void scrubbedBeforeCallPendingUntilDecidedAndIdempotent() throws Exception {
        as("ten_a1", "clinician");
        String key = "s" + (++n);
        var r = JSON.readTree(mvc.perform(post(B + "/suggestions").header("Idempotency-Key", key).contentType("application/json").content(TEXT.replace("Mme Synthetique", "Mme Synthetique").replace("}", ",\"patientNameHint\":\"Synthetique\"}"))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(PROMPTS).hasSize(1);
        assertThat(PROMPTS.get(0)).doesNotContain("Synthetique", "677 12 34 56", "2026-10-01").contains("[PHONE_REDACTED]");
        assertThat(r.get("suggestion").asString()).doesNotContain("677 12 34 56").contains("MOCK SUGGESTION");   // output re-scrubbed
        assertThat(r.get("status").asString()).isEqualTo("PENDING_REVIEW");
        String id = r.get("id").asString();
        // idempotent replay does not call the model again; a different body is a conflict
        mvc.perform(post(B + "/suggestions").header("Idempotency-Key", key).contentType("application/json").content(TEXT.replace("}", ",\"patientNameHint\":\"Synthetique\"}"))).andExpect(status().isCreated());
        assertThat(PROMPTS).hasSize(1);
        mvc.perform(post(B + "/suggestions").header("Idempotency-Key", key).contentType("application/json").content(TEXT.replace("fever", "cough"))).andExpect(status().isConflict());
        // the governance log decides it
        mvc.perform(post(B + "/decisions").header("Idempotency-Key", "d" + n).contentType("application/json").content("{\"suggestionRef\":\"" + id + "\",\"decision\":\"REJECT\",\"reason\":\"not accurate\",\"signoffReference\":\"SO-SYN-1\"}")).andExpect(status().isCreated());
        assertThat(JSON.readTree(mvc.perform(get(B + "/suggestions/" + id)).andReturn().getResponse().getContentAsString()).get("status").asString()).isEqualTo("REJECT");
        // other tenant cannot read it
        as("ten_a2", "clinician");
        mvc.perform(get(B + "/suggestions/" + id)).andExpect(status().isNotFound());
        // the raw text is not stored
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement(); var rs = s.executeQuery("select count(*) from analytics_ai.ai_services_suggestion where suggestion_text like '%Synthetique%' or purpose like '%677%'")) {
            rs.next();
            assertThat(rs.getInt(1)).isZero();
        }
    }

    @Test
    void mockIsDeterministic() {
        var m = new MockAiModelAdapter();
        assertThat(m.complete("m", "abc")).isEqualTo(m.complete("m", "abc")).isNotEqualTo(m.complete("m", "abd"));
    }

    @Test
    void providerAdapterSendsScrubbedPromptWithResolvedCredentialAndFailsClosedUnconfigured() throws Exception {
        AtomicReference<String> auth = new AtomicReference<>(), body = new AtomicReference<>();
        HttpServer srv = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        srv.createContext("/v1/complete", ex -> {
            auth.set(ex.getRequestHeaders().getFirst("Authorization"));
            body.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] out = "{\"text\":\"draft ok\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        srv.start();
        try {
            var tmp = java.nio.file.Files.createTempFile("ai-cred", ".txt");
            java.nio.file.Files.writeString(tmp, "synthetic-credential\n");
            var adapter = new ProviderAiModelAdapter("http://127.0.0.1:" + srv.getAddress().getPort() + "/v1/complete", "file:" + tmp);
            assertThat(adapter.complete("m", "scrubbed prompt")).isEqualTo("draft ok");
            assertThat(auth.get()).isEqualTo("Bearer synthetic-credential");
            assertThat(JSON.readTree(body.get()).get("prompt").asString()).isEqualTo("scrubbed prompt");
        } finally {
            srv.stop(0);
        }
        assertThatThrownBy(() -> new ProviderAiModelAdapter("", "env:X").complete("m", "p")).isInstanceOf(AiNotConfiguredException.class);
        assertThatThrownBy(() -> new ProviderAiModelAdapter("http://example.test/x", "env:X").complete("m", "p")).isInstanceOf(AiNotConfiguredException.class);   // not https
        assertThatThrownBy(() -> new ProviderAiModelAdapter("https://example.test/x", "env:OPES_SURELY_UNSET_VAR").complete("m", "p")).isInstanceOf(AiNotConfiguredException.class);
    }

    @Test
    void secretReferencesRejectLiteralsAndResolveEnv() {
        assertThat(SecretReferences.resolve("env:K", Map.of("K", "v"))).contains("v");
        assertThat(SecretReferences.resolve("env:MISSING", Map.of())).isEmpty();
        assertThat(SecretReferences.resolve(null, Map.of())).isEmpty();
        assertThatThrownBy(() -> SecretReferences.resolve("sk-literal-secret", Map.of())).isInstanceOf(IllegalArgumentException.class);
    }
}
