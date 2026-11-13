package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.analytics_ai.application.AiNerScrubService;
import com.opeshealth.analytics_ai.application.AiNerScrubService.AiDisabledException;
import com.opeshealth.analytics_ai.application.AiPorts.AiAuditPort;
import com.opeshealth.analytics_ai.domain.RegexScrubber;
import com.opeshealth.analytics_ai.infrastructure.JdbcAiAudit;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.research_ctms.domain.ResearchExportPolicy;
import com.opeshealth.research_ctms.domain.ResearchExportPolicy.Decision;
import com.opeshealth.research_ctms.domain.StudyPseudonymizer;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ResearchAndAiTest {

    private static EmbeddedPostgres pg;
    private static JdbcTemplate jdbc;
    private static RlsTenantScopedTransactions tx;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        DataSource owner = pg.getPostgresDatabase();
        Flyway.configure().dataSource(owner)
                .locations("classpath:db/migration/platform", "classpath:db/migration/analytics_ai", "classpath:db/migration/research_ctms")
                .load().migrate();
        try (Connection c = owner.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ai_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name, ai_enabled) VALUES ('ten_ai_on','On',true),('ten_ai_off','Off',false)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ai_login", "postgres"), "ai_login", "x");
        jdbc = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), jdbc);
    }

    @AfterAll
    static void stop() throws Exception {
        pg.close();
    }

    private static TenantContext ctx(String t, String... roles) {
        return new TenantContext(t, Set.of("*"), "u1", Set.of(roles), false);
    }

    private static JsonNode golden() throws Exception {
        try (InputStream in = ResearchAndAiTest.class.getResourceAsStream("/golden/deid-vectors.json")) {
            return JsonMapper.builder().build().readTree(in);
        }
    }

    @Test
    void scrubberMatchesExpressGoldenVectors() throws Exception {
        for (JsonNode v : golden().get("scrub")) {
            String hint = v.get("hint").isNull() ? null : v.get("hint").asString();
            RegexScrubber.Result r = RegexScrubber.scrub(v.get("input").asString(), hint);
            assertThat(r.scrubbedText()).isEqualTo(v.get("scrubbed").asString());
            assertThat(r.redactionCount()).isEqualTo(v.get("count").asInt());
        }
    }

    @Test
    void pseudonymMatchesExpressGoldenVector() throws Exception {
        JsonNode g = golden();
        assertThat(StudyPseudonymizer.hmacHexUpper("salt-key-1", "PT-RES::p123")).isEqualTo(g.get("hmac").asString());
        assertThat(StudyPseudonymizer.token("PT-RES", "p123", "salt-key-1")).isEqualTo(g.get("token").asString());
        assertThat(StudyPseudonymizer.token("PT-RES", "p123", "other-salt")).isNotEqualTo(g.get("token").asString());
        assertThatThrownBy(() -> StudyPseudonymizer.token("PT-RES", "p", " ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void policyMatrixMatchesExpress() {
        assertThat(ResearchExportPolicy.decideDeidentified(Set.of("clinician"))).isEqualTo(Decision.ALLOW);
        assertThat(ResearchExportPolicy.decideDeidentified(Set.of("patient"))).isEqualTo(Decision.FORBIDDEN);
        assertThat(ResearchExportPolicy.decideDeidentified(Set.of("fhir_partner"))).isEqualTo(Decision.FORBIDDEN);
        assertThat(ResearchExportPolicy.decideIdentified(Set.of("clinician"), true)).isEqualTo(Decision.FORBIDDEN);
        assertThat(ResearchExportPolicy.decideIdentified(Set.of("admin"), false)).isEqualTo(Decision.STEP_UP_REQUIRED);
        assertThat(ResearchExportPolicy.decideIdentified(Set.of("admin"), true)).isEqualTo(Decision.ALLOW);
        assertThat(ResearchExportPolicy.mayRotateSalt(Set.of("saas_admin"))).isTrue();
        assertThat(ResearchExportPolicy.mayRotateSalt(Set.of("admin"))).isFalse();
    }

    @Test
    void crossFacilityNeedsResearchRoleAndActiveConsentOnly() {
        assertThat(ResearchExportPolicy.mayExportCrossFacility(Set.of("research_officer"))).isTrue();
        assertThat(ResearchExportPolicy.mayExportCrossFacility(Set.of("saas_admin"))).isTrue();
        assertThat(ResearchExportPolicy.mayExportCrossFacility(Set.of("admin"))).isFalse();
        assertThat(ResearchExportPolicy.mayExportCrossFacility(Set.of("clinician"))).isFalse();
        assertThat(ResearchExportPolicy.eligibleFacilities(Map.of("f1", "active", "f2", "pending", "f3", "revoked", "f4", "active")))
                .containsExactly("f1", "f4");
    }

    @Test
    void aiDisabledByDefaultAndNeverCallsModel() {
        List<String> calls = new ArrayList<>();
        TenantFeatureFlags flags = new JdbcTenantFeatureFlags(tx, jdbc);
        AiNerScrubService svc = new AiNerScrubService(flags, (m, p) -> { calls.add(p); return "x"; },
                new JdbcAiAudit(tx, jdbc), "configured-model");
        assertThatThrownBy(() -> svc.suggest(ctx("ten_ai_off"), null, "text", null)).isInstanceOf(AiDisabledException.class);
        assertThat(calls).isEmpty();
        assertThat(flags.aiEnabled(ctx("ten_ai_on"))).isTrue();
    }

    @Test
    void modelOnlySeesScrubbedTextAndEverythingIsAudited() {
        List<String> prompts = new ArrayList<>();
        AiNerScrubService svc = new AiNerScrubService(new JdbcTenantFeatureFlags(tx, jdbc),
                (m, p) -> { prompts.add(m + "|" + p); return "echo jean.d@example.org " + p; },
                new JdbcAiAudit(tx, jdbc), "configured-model");
        var out = svc.suggest(ctx("ten_ai_on"), "f1", "Mail jean.d@example.org phone +237 677 12 34 56", null);
        assertThat(prompts).hasSize(1);
        assertThat(prompts.get(0)).startsWith("configured-model|").doesNotContain("example.org").doesNotContain("677");
        assertThat(out.suggestion()).doesNotContain("example.org");
        assertThat(out.redactionCount()).isEqualTo(2);
        String state = tx.execute(ctx("ten_ai_on"), () -> jdbc.queryForObject(
                "select human_decision from analytics_ai.ai_decision_audit_log where audit_id = ?", String.class, out.auditId()));
        assertThat(state).isEqualTo("PENDING_HUMAN_REVIEW");
        svc.recordHumanDecision(ctx("ten_ai_on"), out.auditId(), "ACCEPTED");
        String after = tx.execute(ctx("ten_ai_on"), () -> jdbc.queryForObject(
                "select human_decision from analytics_ai.ai_decision_audit_log where audit_id = ?", String.class, out.auditId()));
        assertThat(after).isEqualTo("ACCEPTED");
        assertThatThrownBy(() -> svc.recordHumanDecision(ctx("ten_ai_on"), out.auditId(), "ACCEPTED")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> svc.recordHumanDecision(ctx("ten_ai_on"), UUID.randomUUID(), "MAYBE")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void blankModelNameFailsClosed() {
        AiNerScrubService svc = new AiNerScrubService(new JdbcTenantFeatureFlags(tx, jdbc), (m, p) -> "x",
                new JdbcAiAudit(tx, jdbc), " ");
        assertThatThrownBy(() -> svc.suggest(ctx("ten_ai_on"), null, "t", null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void auditLogIsTenantIsolated() {
        AiAuditPort audit = new JdbcAiAudit(tx, jdbc);
        UUID id = audit.recordRequest("ten_ai_on", null, "u1", "m", "h", 0, "r");
        Integer other = tx.execute(ctx("ten_ai_off"), () -> jdbc.queryForObject(
                "select count(*) from analytics_ai.ai_decision_audit_log where audit_id = ?", Integer.class, id));
        assertThat(other).isZero();
    }
}
