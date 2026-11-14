package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.platform.application.OutboxRelay;
import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.application.TenantJobRunner;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantDirectory;
import com.opeshealth.platform.infrastructure.persistence.PlatformJobsConfig;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Tenant enumeration (SECURITY DEFINER function, no RLS bypass) and the per-tenant job runner on real PostgreSQL as the NOBYPASSRLS role. */
class TenantJobsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations("classpath:db/migration/platform").load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE jobs_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_j1','J1'),('ten_j2','J2'),('ten_j3','J3')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("jobs_login", "postgres"), "jobs_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String t) { return new TenantContext(t, Set.of("*"), "system:jobs", Set.of("system"), false); }

    private static void seed(String tenant, int n) {
        tx.execute(ctx(tenant), () -> {
            for (int i = 0; i < n; i++)
                app.update("insert into platform.outbox_events (event_id, tenant_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, 'T', '1', 'E', '{}'::jsonb)", UUID.randomUUID(), tenant);
            return null;
        });
    }

    private static int unpublished(String tenant) {
        return tx.execute(ctx(tenant), () -> app.queryForObject("select count(*) from platform.outbox_events where published_at is null", Integer.class));
    }

    @Test
    void enumerationListsAllTenantsWithoutOpeningAnyBusinessTable() {
        assertThat(new JdbcTenantDirectory(app).tenantIds()).containsExactly("ten_j1", "ten_j2", "ten_j3");
        // the app role itself still sees nothing of platform.tenants without a tenant binding, and nothing of other tenants' rows with one
        assertThat(app.queryForObject("select count(*) from platform.tenants", Integer.class)).isZero();
        assertThat(tx.execute(ctx("ten_j1"), () -> app.queryForObject("select count(*) from platform.tenants", Integer.class))).isEqualTo(1);
        seed("ten_j1", 1);
        assertThat(app.queryForObject("select count(*) from platform.outbox_events", Integer.class)).isZero();   // listing ids opened no data
    }

    @Test
    void oneFailingTenantDoesNotStopTheOthersAndRerunsAreIdempotent() {
        seed("ten_j1", 2);
        seed("ten_j2", 3);
        seed("ten_j3", 1);
        List<String> published = new ArrayList<>();
        OutboxRelay relay = new OutboxRelay(tx, app, (id, t, type, payload, attrs) -> published.add(t), 2);   // bounded batch of 2
        TenantJob job = new TenantJob() {
            @Override public String name() { return "test.relay"; }
            @Override public int run(TenantContext c) {
                if (c.tenantId().equals("ten_j1")) throw new IllegalStateException("boom with secret-looking data");
                return relay.relay(c);
            }
        };
        TenantJobRunner runner = new TenantJobRunner(new JdbcTenantDirectory(app), List.of(job));

        var first = runner.runOnce().get(0);
        assertThat(first.tenantsRun()).isEqualTo(2);
        assertThat(first.tenantsFailed()).isEqualTo(1);
        assertThat(first.processed()).isEqualTo(3);              // ten_j2: batch of 2, ten_j3: 1
        assertThat(unpublished("ten_j1")).isEqualTo(2);          // the failing tenant is untouched and will be retried
        assertThat(unpublished("ten_j2")).isEqualTo(1);          // bounded batch: the rest waits for the next pass
        assertThat(unpublished("ten_j3")).isZero();

        var second = runner.runOnce().get(0);                   // re-run drains the remainder, nothing is published twice
        assertThat(second.processed()).isEqualTo(1);
        assertThat(published.stream().filter("ten_j2"::equals).count()).isEqualTo(3);
        assertThat(published.stream().filter("ten_j3"::equals).count()).isEqualTo(1);
        assertThat(runner.runOnce().get(0).processed()).isZero(); // idempotent once drained
    }

    @Test
    void jobsReceiveASystemContextBoundToEachTenantAndStopHaltsNewWork() {
        List<String> seen = new ArrayList<>();
        TenantJob job = new TenantJob() {
            @Override public String name() { return "test.ctx"; }
            @Override public int run(TenantContext c) {
                assertThat(c.hasRole("system")).isTrue();
                seen.add(c.tenantId());
                return 0;
            }
        };
        TenantJobRunner runner = new TenantJobRunner(new JdbcTenantDirectory(app), List.of(job));
        runner.runOnce();
        assertThat(seen).containsExactly("ten_j1", "ten_j2", "ten_j3");
        seen.clear();
        runner.stop();
        runner.runOnce();
        assertThat(seen).isEmpty();
    }

    @Test
    void aFailingTenantListingIsContained() {
        TenantJobRunner runner = new TenantJobRunner(() -> { throw new IllegalStateException("db down"); }, List.of());
        assertThat(runner.runOnce()).isEmpty();
    }

    @Test
    void jobsAreOffByDefault() {
        new ApplicationContextRunner().withUserConfiguration(PlatformJobsConfig.class).run(c -> {
            assertThat(c).doesNotHaveBean(TenantJobRunner.class);
            assertThat(c).doesNotHaveBean(PlatformJobsConfig.TenantJobScheduler.class);
        });
        new ApplicationContextRunner().withUserConfiguration(PlatformJobsConfig.class).withPropertyValues("opes.jobs.enabled=false").run(c -> assertThat(c).doesNotHaveBean(TenantJobRunner.class));
    }
}
