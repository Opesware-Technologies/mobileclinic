package com.opeshealth.analytics_ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.analytics_ai.api.AiProblemAdvice;
import com.opeshealth.analytics_ai.api.AiServicesController;
import com.opeshealth.analytics_ai.application.AiGovernanceService;
import com.opeshealth.analytics_ai.infrastructure.JdbcAiGovernanceStore;
import com.opeshealth.platform.api.ProblemAdvice;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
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

/** Module 84 governance on real PostgreSQL as the NOBYPASSRLS app role: kill switch 404, role before body, idempotency, insert-only, RLS isolation, audit. */
class AiServicesGovernanceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate owner;
    private static MockMvc mvc;
    private static final List<String> AUDITS = new ArrayList<>();
    private static final String B = "/api/v1/analytics-ai/ai-services";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations("classpath:db/migration/platform", "classpath:db/migration/analytics_ai").load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ais_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_s1','S1'), ('ten_s2','S2'), ('ten_s3','S3')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_s1','api.ai_services',true), ('ten_s2','api.ai_services',true)");   // ten_s3: no row = OFF
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ais_login", "postgres"), "ais_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var svc = new AiGovernanceService(new JdbcTenantFeatureFlags(tx, app), tx, new JdbcAiGovernanceStore(app), (ctx, f, a, e, d) -> AUDITS.add(a + "|" + d));
        mvc = MockMvcBuilders.standaloneSetup(new AiServicesController(svc)).setControllerAdvice(new ProblemAdvice(), new AiProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static void as(String tenant, String role) { TenantContextHolder.set(new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false)); }

    private static final String ACCEPT = "{\"suggestionRef\":\"s-1\",\"decision\":\"ACCEPT\",\"signoffReference\":\"SO-1\"}";

    @Test
    void flagOffIsA404BeforeRoleAndBody() throws Exception {
        as("ten_s3", "nurse");
        mvc.perform(post(B + "/decisions").header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isNotFound());
        mvc.perform(get(B + "/decisions")).andExpect(status().isNotFound());
        mvc.perform(get(B + "/monitoring-records")).andExpect(status().isNotFound());
    }

    @Test
    void roleIsCheckedBeforeBody() throws Exception {
        as("ten_s1", "nurse");
        mvc.perform(post(B + "/decisions").header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isForbidden());
        as("ten_s1", "clinician");
        mvc.perform(post(B + "/monitoring-records").header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isForbidden());
        mvc.perform(get(B + "/decisions")).andExpect(status().isForbidden());
        mvc.perform(post(B + "/decisions").header("Idempotency-Key", "k").contentType("application/json").content("{}")).andExpect(status().isBadRequest());
    }

    @Test
    void decisionValidationIdempotencyAndAudit() throws Exception {
        as("ten_s1", "clinician");
        mvc.perform(post(B + "/decisions").contentType("application/json").content(ACCEPT)).andExpect(status().isBadRequest());   // key required
        mvc.perform(post(B + "/decisions").header("Idempotency-Key", "v1").contentType("application/json").content("{\"suggestionRef\":\"s\",\"decision\":\"EDIT\",\"signoffReference\":\"x\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(B + "/decisions").header("Idempotency-Key", "v2").contentType("application/json").content("{\"suggestionRef\":\"s\",\"decision\":\"REJECT\",\"signoffReference\":\"x\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(B + "/decisions").header("Idempotency-Key", "v3").contentType("application/json").content("{\"suggestionRef\":\"s\",\"decision\":\"ACCEPT\"}")).andExpect(status().isBadRequest());
        int before = AUDITS.size();
        mvc.perform(post(B + "/decisions").header("Idempotency-Key", "i1").contentType("application/json").content(ACCEPT)).andExpect(status().isCreated());
        mvc.perform(post(B + "/decisions").header("Idempotency-Key", "i1").contentType("application/json").content(ACCEPT)).andExpect(status().isCreated());   // replay
        mvc.perform(post(B + "/decisions").header("Idempotency-Key", "i1").contentType("application/json").content(ACCEPT.replace("s-1", "s-2"))).andExpect(status().isConflict());
        assertThat(AUDITS).hasSize(before + 1);
        assertThat(owner.queryForObject("select count(*) from analytics_ai.ai_services_decision where tenant_id = 'ten_s1' and idempotency_key = 'i1'", Integer.class)).isEqualTo(1);
        mvc.perform(post(B + "/decisions").header("Idempotency-Key", "i2").contentType("application/json").content("{\"suggestionRef\":\"s-1\",\"decision\":\"EDIT\",\"editedText\":\"better\",\"signoffReference\":\"SO-2\"}")).andExpect(status().isCreated());
        mvc.perform(post(B + "/decisions").header("Idempotency-Key", "i3").contentType("application/json").content("{\"suggestionRef\":\"s-1\",\"decision\":\"REJECT\",\"reason\":\"unsafe\",\"signoffReference\":\"SO-3\"}")).andExpect(status().isCreated());
    }

    @Test
    void monitoringRecordsAreAdminOnlyAndTenantIsolated() throws Exception {
        as("ten_s1", "admin");
        String m = "{\"modelName\":\"m\",\"metricName\":\"accuracy\",\"metricValue\":0.91,\"sampleSize\":120,\"periodStart\":\"2026-10-01\",\"periodEnd\":\"2026-10-31\"}";
        mvc.perform(post(B + "/monitoring-records").header("Idempotency-Key", "m1").contentType("application/json").content(m)).andExpect(status().isCreated());
        mvc.perform(post(B + "/monitoring-records").header("Idempotency-Key", "m2").contentType("application/json").content(m.replace("2026-10-31", "2026-09-01"))).andExpect(status().isBadRequest());
        mvc.perform(post(B + "/monitoring-records").header("Idempotency-Key", "m3").contentType("application/json").content(m.replace("2026-10-31", "31/10"))).andExpect(status().isBadRequest());
        String s1 = mvc.perform(get(B + "/monitoring-records")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(s1).contains("accuracy");
        as("ten_s2", "admin");
        assertThat(mvc.perform(get(B + "/monitoring-records")).andReturn().getResponse().getContentAsString()).doesNotContain("accuracy");
        assertThat(mvc.perform(get(B + "/decisions")).andReturn().getResponse().getContentAsString()).doesNotContain("SO-1");
    }

    @Test
    void bothLogsAreInsertOnlyEvenForTheOwner() {
        owner.update("insert into analytics_ai.ai_services_decision (decision_id, tenant_id, suggestion_ref, decision, signoff_reference, decided_by, idempotency_key, request_hash) values (gen_random_uuid(),'ten_s1','r','ACCEPT','s','u','seal','h')");
        assertThatThrownBy(() -> owner.update("update analytics_ai.ai_services_decision set decision = 'REJECT' where idempotency_key = 'seal'")).rootCause().hasMessageContaining("insert-only");
        assertThatThrownBy(() -> owner.update("delete from analytics_ai.ai_services_decision where idempotency_key = 'seal'")).rootCause().hasMessageContaining("insert-only");
    }
}
