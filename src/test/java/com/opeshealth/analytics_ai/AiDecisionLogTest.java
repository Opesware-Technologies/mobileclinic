package com.opeshealth.analytics_ai;

import com.opeshealth.analytics_ai.api.AiServicesController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.analytics_ai.api.AiNerScrubController;
import com.opeshealth.analytics_ai.api.AiProblemAdvice;
import com.opeshealth.analytics_ai.application.AiNerScrubService;
import com.opeshealth.analytics_ai.infrastructure.JdbcAiAudit;
import com.opeshealth.platform.api.ProblemAdvice;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The AI decision log on real PostgreSQL as the NOBYPASSRLS app role: sealed rows, roles, RLS read+write isolation, flag gating, fail-closed model, no real model call. */
class AiDecisionLogTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RlsTenantScopedTransactions tx;
    private static MockMvc mvc;
    private static final List<String> MODEL_PROMPTS = new ArrayList<>();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations("classpath:db/migration/platform", "classpath:db/migration/analytics_ai").load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE aid_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name, ai_enabled) VALUES ('ten_ai1','A1',true), ('ten_ai2','A2',true), ('ten_ai3','A3',false)");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) SELECT t, 'api.analytics_ai', true FROM unnest(ARRAY['ten_ai1','ten_ai2','ten_ai3']) t");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("aid_login", "postgres"), "aid_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var audit = new JdbcAiAudit(tx, app);
        var svc = new AiNerScrubService(flags, (m, p) -> { MODEL_PROMPTS.add(p); return "suggestion " + p; }, audit, "test-model");   // a lambda: no real model is ever called
        mvc = MockMvcBuilders.standaloneSetup(new AiNerScrubController(svc, audit, flags)).setControllerAdvice(new ProblemAdvice(), new AiProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static void as(String tenant, String role, String... fac) { TenantContextHolder.set(new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false)); }

    private static JsonNode json(org.springframework.test.web.servlet.ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    private String scrub(String body) throws Exception {
        return json(mvc.perform(post("/api/v1/analytics-ai/ner-scrub-requests").contentType("application/json").content(body)).andExpect(status().isOk())).get("auditId").asString();
    }

    @Test
    void decisionIsRecordedOnceByAHumanAndThenSealed() throws Exception {
        as("ten_ai1", "clinician", "*");
        String id = scrub("{\"rawText\":\"Patient Jean Mbarga phone +237 677 88 99 00\",\"facilityId\":\"f1\"}");
        assertThat(MODEL_PROMPTS.get(MODEL_PROMPTS.size() - 1)).doesNotContain("677").doesNotContain("Mbarga");
        mvc.perform(put("/api/v1/analytics-ai/ai-decisions/" + id).contentType("application/json").content("{\"decision\":\"EDITED\"}")).andExpect(status().isNoContent());
        // a second decision is refused (409) and the first stays
        mvc.perform(put("/api/v1/analytics-ai/ai-decisions/" + id).contentType("application/json").content("{\"decision\":\"ACCEPTED\"}")).andExpect(status().isConflict());
        mvc.perform(put("/api/v1/analytics-ai/ai-decisions/" + id).contentType("application/json").content("{\"decision\":\"PENDING_HUMAN_REVIEW\"}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/analytics-ai/ai-decisions/" + UUID.randomUUID()).contentType("application/json").content("{\"decision\":\"ACCEPTED\"}")).andExpect(status().isNotFound());
        as("ten_ai1", "admin", "*");
        JsonNode row = json(mvc.perform(get("/api/v1/analytics-ai/ai-decisions/" + id)).andExpect(status().isOk()));
        assertThat(row.get("humanDecision").asString()).isEqualTo("EDITED");
        assertThat(row.get("decidedBy").asString()).isEqualTo("u-clinician");          // the authenticated actor, not client-supplied
        assertThat(row.get("model").asString()).isEqualTo("test-model");
        assertThat(row.get("requestHash").asString()).hasSize(64);
        assertThat(row.toString()).doesNotContain("Mbarga").doesNotContain("+237");        // hashes only, never text
    }

    @Test
    void databaseSealsTheRowEvenAgainstTheOwner() throws Exception {
        as("ten_ai1", "clinician", "*");
        String pending = scrub("{\"rawText\":\"note a@b.example\"}");
        String decided = scrub("{\"rawText\":\"note c@d.example\"}");
        mvc.perform(put("/api/v1/analytics-ai/ai-decisions/" + decided).contentType("application/json").content("{\"decision\":\"REJECTED\"}")).andExpect(status().isNoContent());
        // decided rows are final
        assertThatThrownBy(() -> owner.update("update analytics_ai.ai_decision_audit_log set human_decision = 'ACCEPTED', decided_by = 'x', decided_at = now() where audit_id = ?::uuid", decided)).rootCause().hasMessageContaining("final");
        // request content can never change, even while pending
        assertThatThrownBy(() -> owner.update("update analytics_ai.ai_decision_audit_log set request_hash = repeat('a', 64) where audit_id = ?::uuid", pending)).rootCause().hasMessageContaining("only the human decision");
        assertThatThrownBy(() -> owner.update("update analytics_ai.ai_decision_audit_log set model = 'other' where audit_id = ?::uuid", pending)).rootCause().hasMessageContaining("only the human decision");
        // never deleted
        assertThatThrownBy(() -> owner.update("delete from analytics_ai.ai_decision_audit_log where audit_id = ?::uuid", pending)).rootCause().hasMessageContaining("never deleted");
        assertThatThrownBy(() -> tx.execute(new TenantContext("ten_ai1", Set.of("*"), "u", Set.of("admin"), false), () -> app.update("delete from analytics_ai.ai_decision_audit_log"))).isInstanceOf(Exception.class);
        // vocabulary and consistency are database constraints
        assertThatThrownBy(() -> owner.update("update analytics_ai.ai_decision_audit_log set human_decision = 'MAYBE', decided_by = 'x', decided_at = now() where audit_id = ?::uuid", pending)).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> owner.update("update analytics_ai.ai_decision_audit_log set human_decision = 'ACCEPTED' where audit_id = ?::uuid", pending)).isInstanceOf(Exception.class);   // no decider recorded
    }

    @Test
    void rolesFlagAndAiOptInAreEnforced() throws Exception {
        as("ten_ai1", "receptionist", "*");
        mvc.perform(post("/api/v1/analytics-ai/ner-scrub-requests").contentType("application/json").content("{\"rawText\":\"x\"}")).andExpect(status().isForbidden());
        as("ten_ai1", "clinician", "*");
        mvc.perform(get("/api/v1/analytics-ai/ai-decisions")).andExpect(status().isForbidden());                         // read is admin only
        mvc.perform(post("/api/v1/analytics-ai/ner-scrub-requests").contentType("application/json").content("{\"rawText\":\"  \"}")).andExpect(status().isBadRequest());
        as("ten_ai1", "clinician", "f1");
        mvc.perform(post("/api/v1/analytics-ai/ner-scrub-requests").contentType("application/json").content("{\"rawText\":\"x\",\"facilityId\":\"f9\"}")).andExpect(status().isForbidden());
        int before = MODEL_PROMPTS.size();
        as("ten_ai3", "clinician", "*");                                                                                // flag on, tenant has NOT accepted the AI terms
        mvc.perform(post("/api/v1/analytics-ai/ner-scrub-requests").contentType("application/json").content("{\"rawText\":\"x\"}")).andExpect(status().isForbidden());
        assertThat(MODEL_PROMPTS).hasSize(before);                                                                      // the model was never called
        as("ten_ai4", "clinician", "*");
        mvc.perform(get("/api/v1/analytics-ai/ai-decisions")).andExpect(status().isNotFound());                         // unknown tenant / flag off
    }

    @Test
    void tenantsAreIsolatedOnReadAndWrite() throws Exception {
        as("ten_ai1", "clinician", "*");
        String id = scrub("{\"rawText\":\"tenant one note\"}");
        as("ten_ai2", "admin", "*");
        mvc.perform(get("/api/v1/analytics-ai/ai-decisions/" + id)).andExpect(status().isNotFound());
        assertThat(json(mvc.perform(get("/api/v1/analytics-ai/ai-decisions")).andExpect(status().isOk())).get("items").toString()).doesNotContain(id);
        as("ten_ai2", "clinician", "*");
        mvc.perform(put("/api/v1/analytics-ai/ai-decisions/" + id).contentType("application/json").content("{\"decision\":\"ACCEPTED\"}")).andExpect(status().isNotFound());   // cannot decide another tenant's request
        // WRITE isolation at the database: tenant two's session cannot insert a row for tenant one
        assertThatThrownBy(() -> tx.execute(new TenantContext("ten_ai2", Set.of("*"), "u", Set.of("admin"), false), () -> app.update(
                "insert into analytics_ai.ai_decision_audit_log (audit_id, tenant_id, actor_id, model, request_hash, redaction_count) values (gen_random_uuid(), 'ten_ai1', 'x', 'm', repeat('a',64), 0)")))
                .isInstanceOf(Exception.class);
    }

    @Test
    void listFiltersByDecisionAndPaginates() throws Exception {
        as("ten_ai2", "clinician", "*");
        String a = scrub("{\"rawText\":\"one\"}");
        scrub("{\"rawText\":\"two\"}");
        scrub("{\"rawText\":\"three\"}");
        mvc.perform(put("/api/v1/analytics-ai/ai-decisions/" + a).contentType("application/json").content("{\"decision\":\"ACCEPTED\"}")).andExpect(status().isNoContent());
        as("ten_ai2", "admin", "*");
        JsonNode accepted = json(mvc.perform(get("/api/v1/analytics-ai/ai-decisions?humanDecision=ACCEPTED")).andExpect(status().isOk()));
        assertThat(accepted.get("items")).hasSize(1);
        JsonNode p1 = json(mvc.perform(get("/api/v1/analytics-ai/ai-decisions?humanDecision=PENDING_HUMAN_REVIEW&limit=1")).andExpect(status().isOk()));
        assertThat(p1.get("items")).hasSize(1);
        assertThat(p1.get("nextCursor").asString()).isNotBlank();
        mvc.perform(get("/api/v1/analytics-ai/ai-decisions?humanDecision=BOGUS")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/analytics-ai/ai-decisions?cursor=garbage")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/analytics-ai/ai-decisions/not-a-uuid")).andExpect(status().isNotFound());
    }

    @Test
    void noModelConfiguredFailsClosed() {
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var svc = new AiNerScrubService(flags, (m, p) -> { throw new AssertionError("model must not be called"); }, new JdbcAiAudit(tx, app), "");
        assertThatThrownBy(() -> svc.suggest(new TenantContext("ten_ai1", Set.of("*"), "u", Set.of("clinician"), false), null, "text", null)).isInstanceOf(IllegalStateException.class);
    }

    /** OpenAPI is the source of truth: every analytics_ai route is declared with the same method, and vice versa. */
    @Test
    void specAndControllerAgree() throws Exception {
        Set<String> routes = new TreeSet<>();
        for (Class<?> controller : new Class<?>[] {AiNerScrubController.class, AiServicesController.class, com.opeshealth.analytics_ai.api.AiSuggestionsController.class}) {
            String base = controller.getAnnotation(RequestMapping.class).value()[0];
            for (Method m : controller.getDeclaredMethods()) {
                if (m.getAnnotation(GetMapping.class) != null) routes.add("GET " + base + first(m.getAnnotation(GetMapping.class).value()));
                if (m.getAnnotation(PostMapping.class) != null) routes.add("POST " + base + first(m.getAnnotation(PostMapping.class).value()));
                if (m.getAnnotation(PutMapping.class) != null) routes.add("PUT " + base + first(m.getAnnotation(PutMapping.class).value()));
            }
        }
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> declared = new TreeSet<>();
        for (var e : spec.get("paths").properties()) {
            if (!e.getKey().startsWith("/api/v1/analytics-ai")) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).isNotBlank();
            }
        }
        assertThat(routes).containsExactlyInAnyOrderElementsOf(declared);
    }

    private static String first(String[] v) { return v.length == 0 ? "" : v[0]; }
}
