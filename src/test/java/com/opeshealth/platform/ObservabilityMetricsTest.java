package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.platform.application.OpesMetrics;
import com.opeshealth.platform.application.SyncService;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.application.TenantJobRunner;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.observability.MicrometerOpesMetrics;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** D270/D271: the OPES meters are registered, move, and never carry a tenant/facility/patient/actor tag or identifier value. */
class ObservabilityMetricsTest {
    private static final String TENANT = "ten_obs7731";
    private static final String FACILITY = "fac_obs9912";
    private static final Set<String> FORBIDDEN_KEYS = Set.of("tenant", "tenantid", "tenant_id", "facility", "facilityid", "facility_id",
            "patient", "patientid", "patient_id", "actor", "user", "userid", "user_id");

    private static EmbeddedPostgres pg;
    private static final MeterRegistry REGISTRY = new SimpleMeterRegistry();
    private static final OpesMetrics METRICS = new MicrometerOpesMetrics(REGISTRY);
    private static SyncService sync;
    private static JdbcTemplate ownerJdbc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        DataSource owner = pg.getPostgresDatabase();
        Flyway.configure().dataSource(owner).locations("classpath:db/migration/platform").load().migrate();
        try (Connection c = owner.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE obs_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('" + TENANT + "','Obs')");
        }
        ownerJdbc = new JdbcTemplate(owner);
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("obs_login", "postgres"), "obs_login", "x");
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        sync = new SyncService(new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), jdbc), jdbc,
                SyncService.DEFAULT_REVIEW_ENTITIES, 100, List.of(), METRICS);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx() { return new TenantContext(TENANT, Set.of(FACILITY), "user_obs5521", Set.of("clinician"), false); }

    private static double count(String name, String... tags) {
        var c = REGISTRY.find(name).tags(tags).counter();
        return c == null ? 0 : c.count();
    }

    @Test
    void syncPushAndPullMoveTheCountersWithEntityAndStatusTags() {
        double pushes = count("opes.sync.requests", "kind", "push");
        sync.push(ctx(), List.of(new Change("obs-op1", "patient", "rec-1", FACILITY, 0, "UPSERT", "{}")));
        sync.push(ctx(), List.of(new Change("obs-op1", "patient", "rec-1", FACILITY, 0, "UPSERT", "{}"),
                new Change("obs-op2", "patient", "rec-2", "fac_other", 0, "UPSERT", "{}")));
        sync.pull(ctx(), 0, 10);
        assertThat(count("opes.sync.requests", "kind", "push")).isEqualTo(pushes + 2);
        assertThat(count("opes.sync.requests", "kind", "pull")).isGreaterThanOrEqualTo(1);
        assertThat(count("opes.sync.records", "entity", "patient", "status", "applied")).isEqualTo(1);
        assertThat(count("opes.sync.records", "entity", "patient", "status", "duplicate")).isEqualTo(1);
        assertThat(count("opes.sync.records", "entity", "patient", "status", "rejected")).isEqualTo(1);
    }

    @Test
    void jobFailureIncrementsTheFailureCounterAndTimerByJobName() {
        TenantJob ok = new TenantJob() {
            @Override public String name() { return "obs.ok_job"; }
            @Override public int run(TenantContext c) { return 1; }
        };
        TenantJob bad = new TenantJob() {
            @Override public String name() { return "obs.bad_job"; }
            @Override public int run(TenantContext c) { throw new IllegalStateException("boom"); }
        };
        new TenantJobRunner(() -> List.of(TENANT, "ten_obs8842"), List.of(ok, bad), METRICS).runOnce();
        assertThat(count("opes.jobs.failures", "job", "obs.bad_job")).isEqualTo(2);
        assertThat(count("opes.jobs.runs", "job", "obs.bad_job", "outcome", "failure")).isEqualTo(2);
        assertThat(count("opes.jobs.runs", "job", "obs.ok_job", "outcome", "success")).isEqualTo(2);
        assertThat(REGISTRY.find("opes.jobs.failures").tags("job", "obs.ok_job").counter()).isNull();
        assertThat(REGISTRY.find("opes.jobs.duration").tags("job", "obs.ok_job").timer().count()).isEqualTo(2);
    }

    @Test
    void idempotencyReplaysAndOtherCountersMove() {
        JdbcIdempotencyKeys keys = new JdbcIdempotencyKeys(ownerJdbc, METRICS);
        double before = count("opes.idempotency.replays");
        assertThat(keys.find(TENANT, "obs-key-1")).isEmpty();
        keys.remember(TENANT, "obs-key-1", "hash", "res-1");
        assertThat(keys.find(TENANT, "obs-key-1")).isPresent();
        assertThat(count("opes.idempotency.replays")).isEqualTo(before + 1);

        METRICS.apiKeyFailure(OpesMetrics.ApiKeyFailure.RATE_LIMITED);
        assertThat(count("opes.api_key.auth_failures", "reason", "rate_limited")).isGreaterThanOrEqualTo(1);
        assertThat(count("opes.api_key.rate_limited")).isGreaterThanOrEqualTo(1);
        METRICS.webhookDelivery(OpesMetrics.WebhookOutcome.RETRY);
        assertThat(count("opes.webhook.deliveries", "outcome", "retry")).isGreaterThanOrEqualTo(1);

        METRICS.outboxBacklog(TENANT, 3, 40);
        METRICS.outboxBacklog("ten_obs8842", 2, 90);
        assertThat(REGISTRY.find("opes.outbox.unpublished").gauge().value()).isEqualTo(5);
        assertThat(REGISTRY.find("opes.outbox.oldest_unpublished_age").gauge().value()).isEqualTo(90);
    }

    @Test
    void identifiersAreCollapsedWhenPassedAsTagValues() {
        METRICS.syncRecord("pat_123456789", "APPLIED");
        assertThat(count("opes.sync.records", "entity", "other", "status", "applied")).isGreaterThanOrEqualTo(1);
    }

    @Test
    void noMeterCarriesAnIdentifierTagKeyOrValue() {
        // exercise everything first so the scan sees the full set of meters
        syncPushAndPullMoveTheCountersWithEntityAndStatusTags2();
        assertThat(REGISTRY.getMeters()).isNotEmpty();
        for (Meter m : REGISTRY.getMeters()) {
            for (Tag t : m.getId().getTags()) {
                assertThat(FORBIDDEN_KEYS).as(m.getId().getName()).doesNotContain(t.getKey().toLowerCase(Locale.ROOT));
                assertThat(t.getValue()).as(m.getId().getName() + " " + t.getKey())
                        .doesNotContain("ten_obs").doesNotContain("fac_obs").doesNotContain("user_obs").doesNotContain("rec-").doesNotContain("obs-op");
            }
        }
    }

    private void syncPushAndPullMoveTheCountersWithEntityAndStatusTags2() {
        sync.push(ctx(), List.of(new Change("obs-scan1", "medication_order", "rec-9", FACILITY, 0, "UPSERT", "{}")));
        new TenantJobRunner(() -> List.of(TENANT), List.of(), METRICS).runOnce();
    }
}
