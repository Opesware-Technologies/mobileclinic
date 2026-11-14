package com.opeshealth.patient_engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_engagement.api.ChatMigrationController;
import com.opeshealth.patient_engagement.api.EngagementProblemAdvice;
import com.opeshealth.patient_engagement.application.ChatMigrationService;
import com.opeshealth.patient_engagement.application.ChatMigrationService.LegacyChatMessage;
import com.opeshealth.patient_engagement.application.ChatMigrationService.LegacyExport;
import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.infrastructure.JdbcEngagementRepository;
import com.opeshealth.patient_engagement.infrastructure.OutboxEngagementEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Legacy staff chat -> patient_engagement.chat_message on real PostgreSQL as the NOBYPASSRLS app role: counts, reasons WITHOUT body text, dry run == real run,
 * idempotent re-run, checksum, RLS read/write isolation, roles, audit row, HTTP. Fixtures are synthetic.
 */
class ChatMigrationTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static ChatMigrationService service;
    private static MockMvc mvc;
    private static final String SECRET = "SYNTH-PHI-MARKER patient has condition X";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ChatMigrationTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cm_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_c' || g, 'C' || g FROM generate_series(1, 5) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_c4', 'api.patient_engagement', true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cm_login", "postgres"), "cm_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        service = new ChatMigrationService(tx, new JdbcEngagementRepository(app), new OutboxEngagementEvents(app), new JdbcMigrationRuns(app));
        mvc = MockMvcBuilders.standaloneSetup(new ChatMigrationController(service, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new EngagementProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext admin(String tenant, String... fac) { return new TenantContext(tenant, Set.of(fac), "mig-admin", Set.of("admin"), false); }

    private static int count(String tenant, String sql, Object... args) { return tx.execute(admin(tenant, "*"), () -> app.queryForObject(sql, Integer.class, args)); }

    private static List<String> counts(Reconciliation.Report r) { return r.entities().stream().map(e -> e.entity() + ":" + e.source() + "/" + e.imported() + "/" + e.skippedExisting() + "/" + e.rejected()).toList(); }

    private static String reasons(Reconciliation.Report r) { return r.entities().stream().flatMap(e -> e.rejections().stream()).map(x -> x.id() + ": " + x.reason()).reduce("", (a, b) -> a + "\n" + b); }

    private static void sane(Reconciliation.Report r) {
        assertThat(r.reconciled()).isTrue();
        for (var e : r.entities()) {
            assertThat(e.checksumMatch()).isTrue();
            assertThat(e.source()).isEqualTo(e.imported() + e.skippedExisting() + e.rejected());
            assertThat(e.rejections()).hasSize(e.rejected());
        }
    }

    private static LegacyChatMessage msg(String id, String text, String ts, String channel) { return new LegacyChatMessage(id, "user-7", "Nurse Synthetic", text, ts, channel); }

    private static LegacyExport export() {
        return new LegacyExport(List.of(
                msg("chat-1", SECRET, "2026-04-01T08:00:00.000Z", "general"),
                msg("chat-2", "Shift handover at 8", "2026-04-01T08:05:00Z", null),          // blank channel -> TypeScript default 'general'
                msg("chat-3", "Ward B round", "2026-04-01T08:06:00Z", "ward-b"),
                msg("chat-1", SECRET, "2026-04-01T08:00:00.000Z", "general"),                // repeated in the file
                msg("chat-time", SECRET, "this morning", "general"),
                msg("chat-blank", "   ", "2026-04-01T08:00:00Z", "general"),
                msg("chat-long", SECRET + "x".repeat(4000), "2026-04-01T08:00:00Z", "general"),
                new LegacyChatMessage("chat-noname", "u", " ", SECRET, "2026-04-01T08:00:00Z", "general"),
                msg("bad id!", SECRET, "2026-04-01T08:00:00Z", "general")));
    }

    @Test
    void importsChatWithoutLeakingBodiesAndIsIdempotent() {
        String t = "ten_c1";
        var c = admin(t, "*");
        var dry = service.run(c, "fac_c", export(), true);
        assertThat(count(t, "select count(*) from patient_engagement.chat_message")).isZero();
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'patient_engagement' and dry_run")).isEqualTo(1);
        var real = service.run(c, "fac_c", export(), false);
        assertThat(counts(dry)).isEqualTo(counts(real)).containsExactly("chatMessages:9/3/1/5");
        sane(dry);
        sane(real);
        assertThat(reasons(real)).contains("chat-time: invalid timestamp", "chat-blank: text is required", "chat-long: text is longer than 4000 characters", "chat-noname: senderName is required", "invalid id");
        assertThat(reasons(real)).doesNotContain("SYNTH-PHI-MARKER").doesNotContain("Shift handover");
        assertThat(count(t, "select count(*) from platform.migration_run where report::text like '%SYNTH-PHI-MARKER%'")).isZero();

        assertThat(count(t, "select count(*) from patient_engagement.chat_message where id = 'chat-1' and sender_actor = 'legacy-import' and sender_name = 'Nurse Synthetic' "
                + "and sent_at = '2026-04-01T08:00:00Z' and facility_id = 'fac_c' and channel_id = 'general'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from patient_engagement.chat_message where id = 'chat-2' and channel_id = 'general'")).isEqualTo(1);

        var again = service.run(c, "fac_c", export(), false);
        sane(again);
        assertThat(counts(again)).containsExactly("chatMessages:9/0/4/5");
        assertThat(count(t, "select count(*) from patient_engagement.chat_message")).isEqualTo(3);
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'patient_engagement' and not dry_run")).isEqualTo(2);
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type = 'patient_engagement.migration.completed' and payload::text not like '%SYNTH%'")).isEqualTo(2);

        // RLS read and write isolation
        assertThat(count("ten_c2", "select count(*) from patient_engagement.chat_message")).isZero();
        assertThatThrownBy(() -> tx.execute(admin("ten_c2", "*"), () -> app.update("insert into patient_engagement.chat_message (tenant_id, id, channel_id, sender_actor, sender_name, body, sent_at) "
                + "values ('ten_c1','x','general','a','n','b',now())"))).isInstanceOf(Exception.class);
        var foreign = service.run(admin("ten_c2", "*"), "fac_c", export(), false);
        assertThat(counts(foreign)).containsExactly("chatMessages:9/3/1/5");               // the other tenant's ids are invisible, so they import independently
        assertThat(count(t, "select count(*) from patient_engagement.chat_message")).isEqualTo(3);

        assertThatThrownBy(() -> service.run(new TenantContext(t, Set.of("*"), "u", Set.of("clinician"), false), "fac_c", export(), true)).isInstanceOf(EngagementException.class).hasMessageContaining("role");
        assertThatThrownBy(() -> service.run(admin(t, "fac_x"), "fac_c", export(), true)).isInstanceOf(EngagementException.class).hasMessageContaining("facility");
    }

    @Test
    void migrationEndpointIsAdminOnlyAndFlagGated() throws Exception {
        String path = "/api/v1/patient-engagement/migrations/chat-messages";
        String body = "{\"facilityId\":\"fac_h\",\"dryRun\":true,\"data\":{\"chatMessages\":[{\"id\":\"h-1\",\"senderId\":\"u\",\"senderName\":\"N\",\"text\":\"hello\",\"timestamp\":\"2026-04-01T08:00:00Z\",\"channelId\":\"general\"}],\"smsLogs\":[]}}";
        TenantContextHolder.set(admin("ten_c3", "*"));
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNotFound());
        TenantContextHolder.set(new TenantContext("ten_c4", Set.of("*"), "u", Set.of("clinician"), false));
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        TenantContextHolder.set(admin("ten_c4", "*"));
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.module").value("patient_engagement")).andExpect(jsonPath("$.reconciled").value(true)).andExpect(jsonPath("$.entities[0].imported").value(1));
        assertThat(count("ten_c4", "select count(*) from patient_engagement.chat_message")).isZero();
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"dryRun\":true,\"data\":{}}")).andExpect(status().isBadRequest());
    }
}
