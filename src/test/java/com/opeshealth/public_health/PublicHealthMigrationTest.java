package com.opeshealth.public_health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.public_health.api.MigrationController;
import com.opeshealth.public_health.api.PublicHealthProblemAdvice;
import com.opeshealth.public_health.application.AlertsMigrationService;
import com.opeshealth.public_health.application.PublicHealthException;
import com.opeshealth.public_health.infrastructure.JdbcPublicHealthRepository;
import com.opeshealth.public_health.infrastructure.OutboxPublicHealthEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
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
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Legacy export -> public_health.alert on real PostgreSQL as the NOBYPASSRLS app role: counts, reasons, dry run == real run, idempotency, checksums, RLS, roles, audit, HTTP. Synthetic fixtures. */
class PublicHealthMigrationTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static AlertsMigrationService service;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PublicHealthMigrationTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE phm_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_p' || g, 'P' || g FROM generate_series(1, 5) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_p1', 'api.public_health', true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("phm_login", "postgres"), "phm_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        service = new AlertsMigrationService(tx, new JdbcPublicHealthRepository(app), new OutboxPublicHealthEvents(app), new JdbcMigrationRuns(app), Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new MigrationController(service, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new PublicHealthProblemAdvice()).build();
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
            assertThat(e.rejections()).allSatisfy(x -> assertThat(x.reason()).isNotBlank());
        }
    }

    private static String alert(String id, String extra) {
        return "{\"id\":\"" + id + "\",\"title\":\"Synthetic cholera advisory\",\"category\":\"epidemic\",\"severity\":\"high\",\"publishedDate\":\"2026-02-03\","
                + "\"description\":\"Synthetic description\",\"region\":\"Littoral\",\"actionRequired\":\"Report suspected cases\"" + extra + "}";
    }

    private static String r(String json, String from, String to) { return json.replace(from, to); }

    private static AlertsMigrationService.LegacyExport export() throws Exception {
        String json = "{\"alerts\":["
                + alert("pha-1", "")
                + "," + r(r(r(alert("pha-2", ""), "\"epidemic\"", "\"ministry_notice\""), ",\"region\":\"Littoral\"", ""), ",\"actionRequired\":\"Report suspected cases\"", "")
                + "," + alert("pha-1", "")                                                      // repeated inside the file
                + "," + r(alert("pha-cat", ""), "\"epidemic\"", "\"rumour\"")
                + "," + r(alert("pha-sev", ""), "\"high\"", "\"extreme\"")
                + "," + r(alert("pha-date", ""), "2026-02-03", "last week")
                + "," + r(alert("pha-nodate", ""), ",\"publishedDate\":\"2026-02-03\"", "")
                + "," + r(alert("pha-title", ""), "Synthetic cholera advisory", " ")
                + "," + r(alert("pha-desc", ""), "\"Synthetic description\"", "\"\"")
                + "," + r(alert("pha-long", ""), "Synthetic cholera advisory", "x".repeat(301))
                + "," + alert("no/slash", "")
                + "]}";
        return JSON.readValue(json, AlertsMigrationService.LegacyExport.class);
    }

    @Test
    void dryRunEqualsRealRunAndRerunIsIdempotent() throws Exception {
        String t = "ten_p1";
        var export = export();
        var c = admin(t, "*");

        var dry = service.run(c, "fac_p", export, true);
        assertThat(count(t, "select count(*) from public_health.alert")).isZero();
        var real = service.run(c, "fac_p", export, false);
        assertThat(counts(dry)).isEqualTo(counts(real));
        assertThat(counts(real)).containsExactly("alerts:11/2/1/8");
        sane(dry);
        sane(real);
        assertThat(reasons(real)).contains("pha-cat: invalid category 'rumour'", "pha-sev: invalid severity 'extreme'", "pha-date: invalid publishedDate", "pha-nodate: publishedDate is required",
                "pha-title: title is required", "pha-desc: description is required", "pha-long: title is longer than 300 characters", "no/slash: invalid id");

        assertThat(count(t, "select count(*) from public_health.alert where id = 'pha-1' and facility_id = 'fac_p' and title = 'Synthetic cholera advisory' and category = 'epidemic' and severity = 'high' "
                + "and published_date = '2026-02-03' and published_at = '2026-02-03T00:00:00Z' and region = 'Littoral' and action_required = 'Report suspected cases' and published_by_actor = 'legacy-import'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from public_health.alert where id = 'pha-2' and category = 'ministry_notice' and region is null and action_required is null")).isEqualTo(1);
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type = 'public_health.alert.published'")).isZero();   // history, not new publications
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type = 'public_health.migration.completed'")).isEqualTo(1);

        var again = service.run(c, "fac_p", export, false);
        assertThat(counts(again)).containsExactly("alerts:11/0/3/8");
        sane(again);
        assertThat(count(t, "select count(*) from public_health.alert")).isEqualTo(2);

        assertThat(count(t, "select count(*) from platform.migration_run where module = 'public_health' and not dry_run")).isEqualTo(2);
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'public_health' and dry_run")).isGreaterThanOrEqualTo(1);

        // RLS: another tenant sees nothing, imports its own copy independently, and cannot write into this tenant
        assertThat(count("ten_p2", "select count(*) from public_health.alert")).isZero();
        assertThat(count("ten_p2", "select count(*) from platform.migration_run")).isZero();
        var foreign = service.run(admin("ten_p2", "*"), "fac_p", export, false);
        assertThat(counts(foreign)).containsExactly("alerts:11/2/1/8");
        assertThat(count(t, "select count(*) from public_health.alert")).isEqualTo(2);
        assertThatThrownBy(() -> tx.execute(admin("ten_p2", "*"), () -> app.update("insert into public_health.alert (tenant_id, id, title, category, severity, published_date, description, published_by_actor, published_at) "
                + "values ('ten_p1', 'x', 't', 'epidemic', 'low', '2026-01-01', 'd', 'a', now())"))).isInstanceOf(RuntimeException.class);

        assertThatThrownBy(() -> service.run(new TenantContext(t, Set.of("*"), "u", Set.of("clinician"), false), "fac_p", export, true)).isInstanceOf(PublicHealthException.class).hasMessageContaining("role");
        assertThatThrownBy(() -> service.run(admin(t, "fac_x"), "fac_p", export, true)).isInstanceOf(PublicHealthException.class).hasMessageContaining("facility");
        assertThatThrownBy(() -> service.run(c, null, export, true)).isInstanceOf(PublicHealthException.class);
    }

    private static org.springframework.test.web.servlet.ResultActions send(String body) throws Exception {
        return mvc.perform(post("/api/v1/public-health/migrations").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void endpointIsAdminOnlyFlagGatedAndReturnsTheReport() throws Exception {
        String body = "{\"facilityId\":\"fac_h\",\"dryRun\":true,\"data\":{\"alerts\":[" + alert("pha-h", "") + "],\"invoices\":[]}}";
        TenantContextHolder.set(admin("ten_p3", "*"));
        send(body).andExpect(status().isNotFound());
        TenantContextHolder.set(new TenantContext("ten_p1", Set.of("*"), "u", Set.of("clinician"), false));
        send(body).andExpect(status().isForbidden());
        TenantContextHolder.set(admin("ten_p1", "*"));
        send(body).andExpect(status().isOk()).andExpect(jsonPath("$.module").value("public_health")).andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.reconciled").value(true)).andExpect(jsonPath("$.entities[0].imported").value(1));
        assertThat(count("ten_p1", "select count(*) from public_health.alert where id = 'pha-h'")).isZero();
        send("{\"dryRun\":true,\"data\":{}}").andExpect(status().isBadRequest());
    }
}
