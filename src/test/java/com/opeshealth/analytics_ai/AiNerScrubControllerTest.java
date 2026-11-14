package com.opeshealth.analytics_ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.analytics_ai.api.AiNerScrubController;
import com.opeshealth.analytics_ai.api.AiNerScrubController.DecisionRequest;
import com.opeshealth.analytics_ai.api.AiNerScrubController.ScrubRequest;
import com.opeshealth.analytics_ai.application.AiNerScrubService;
import com.opeshealth.analytics_ai.infrastructure.JdbcAiAudit;
import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Set;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class AiNerScrubControllerTest {

    private static EmbeddedPostgres pg;
    private static JdbcTemplate jdbc;
    private static DataSource owner;
    private static RlsTenantScopedTransactions tx;
    private static JdbcTenantFeatureFlags flags;
    private static AiNerScrubService scrubService;
    private static AiNerScrubController controller;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        owner = pg.getPostgresDatabase();
        Flyway.configure().dataSource(owner)
                .locations("classpath:db/migration/platform", "classpath:db/migration/analytics_ai")
                .load().migrate();
        try (Connection c = owner.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ai_ctrl_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name, ai_enabled) VALUES ('ten_ai_ctrl','AiCtrl',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ai_ctrl_login", "postgres"), "ai_ctrl_login", "x");
        jdbc = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), jdbc);
        flags = new JdbcTenantFeatureFlags(tx, jdbc);
        scrubService = new AiNerScrubService(flags, (model, prompt) -> "SUGGESTION: " + prompt, new JdbcAiAudit(tx, jdbc), "test-ai-model");
        controller = new AiNerScrubController(scrubService, new JdbcAiAudit(tx, jdbc), flags);
    }

    @AfterAll
    static void stop() throws Exception {
        pg.close();
    }

    @Test
    void controllerGatesOnTenantFlagAndRecordsDecision() throws Exception {
        TenantContext ctx = new TenantContext("ten_ai_ctrl", Set.of("*"), "doctor_1", Set.of("clinician"), false);
        TenantContextHolder.set(ctx);
        try {
            // Flag not enabled yet
            assertThatThrownBy(() -> controller.requestScrub(new ScrubRequest("Note with jean.d@example.org", null, "f1")))
                    .isInstanceOfSatisfying(DocumentStoreException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));

            // Enable tenant flag
            try (Connection c = owner.getConnection(); Statement s = c.createStatement()) {
                s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_ai_ctrl','api.analytics_ai',true)");
            }

            var outcome = controller.requestScrub(new ScrubRequest("Note with jean.d@example.org", null, "f1"));
            assertThat(outcome.scrubbedInput()).doesNotContain("example.org");
            assertThat(outcome.suggestion()).contains("SUGGESTION:");

            // Record decision
            controller.recordDecision(outcome.auditId().toString(), new DecisionRequest("ACCEPTED"));

            // Invalid decision throws BAD_REQUEST
            assertThatThrownBy(() -> controller.recordDecision(outcome.auditId().toString(), new DecisionRequest("INVALID_VAL")))
                    .isInstanceOfSatisfying(DocumentStoreException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        } finally {
            TenantContextHolder.clear();
        }
    }
}
