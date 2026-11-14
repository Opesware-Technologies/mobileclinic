package com.opeshealth.control_plane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.control_plane.api.ControlPlaneController;
import com.opeshealth.control_plane.api.ControlPlaneProblemAdvice;
import com.opeshealth.control_plane.application.ControlPlaneException;
import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.ControlPlaneService;
import com.opeshealth.control_plane.domain.ControlPlane.ImpersonationPolicy;
import com.opeshealth.control_plane.infrastructure.JdbcControlPlaneRepository;
import com.opeshealth.governance.application.AuditChainVerifyJob;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.infrastructure.JdbcAuditRepository;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantJobRunner;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.observability.MicrometerOpesMetrics;
import com.opeshealth.platform.infrastructure.persistence.JdbcAuditVerificationLog;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Pass 6N (D350-D352) on real PostgreSQL as the NOBYPASSRLS app role: per-tenant usage and health for platform_admin only, no PHI in responses, no
 * cross-tenant read for the app role, and the scheduled audit-chain verification job (intact, tampered, interval, metric).
 */
class PlatformOpsTest {
    private static final String PHI_NAME = "Jean-Baptiste Mbarga";
    private static final String PHI_AGG = "pat-77-secret";
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RlsTenantScopedTransactions tx;
    private static ControlPlaneService svc;
    private static AuditService audit;
    private static MockMvc mvc;
    private static final MutableClock clock = new MutableClock(Instant.parse("2026-11-14T10:00:00Z"));

    static final class MutableClock extends Clock {
        volatile Instant now;
        MutableClock(Instant now) { this.now = now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PlatformOpsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ops_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_cp', 'Control plane home'), ('ten_a', 'Tenant A'), ('ten_b', 'Tenant B')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_cp', 'api.platform_admin', true), ('ten_a', 'api.platform_admin', true)");
            // existing metering data of tenant A: two outbox events (one with a PHI-looking payload), one API call; tenant B: one event
            s.execute("INSERT INTO platform.outbox_events (event_id, tenant_id, aggregate_type, aggregate_id, event_type, payload, occurred_at) VALUES "
                    + "(gen_random_uuid(), 'ten_a', 'patient', '" + PHI_AGG + "', 'patient_access.patient.registered', '{\"name\":\"" + PHI_NAME + "\"}', '2026-10-03T08:00:00Z'),"
                    + "(gen_random_uuid(), 'ten_a', 'patient', '" + PHI_AGG + "', 'patient_access.patient.updated', '{\"name\":\"" + PHI_NAME + "\"}', '2026-11-02T08:00:00Z'),"
                    + "(gen_random_uuid(), 'ten_b', 'invoice', 'inv-1', 'revenue_cycle.invoice.created', '{}', '2026-11-02T08:00:00Z')");
            s.execute("INSERT INTO platform.api_clients (tenant_id, client_id, name, created_by, created_at) VALUES ('ten_a', 'c1', 'Client', 'u', now())");
            s.execute("INSERT INTO platform.api_keys (tenant_id, key_id, client_id, prefix, secret_hash, created_by, created_at, expires_at) VALUES ('ten_a', 'k1', 'c1', 'abcdefghij', '"
                    + "0".repeat(64) + "', 'u', now(), now() + interval '1 day')");
            s.execute("INSERT INTO platform.api_usage_events (event_id, tenant_id, key_id, client_id, product_id, http_method, status_code, outcome, occurred_at) VALUES "
                    + "(gen_random_uuid(), 'ten_a', 'k1', 'c1', 'clinical-records', 'GET', 200, 'ok', '2026-11-05T08:00:00Z')");
            s.execute("INSERT INTO platform.sync_ops (tenant_id, op_id, result, created_at) VALUES ('ten_a', 'op-1', '{\"status\":\"APPLIED\"}', '2026-11-13T07:00:00Z')");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ops_login", "postgres"), "ops_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        audit = new AuditService(tx, new JdbcAuditRepository(app), Clock.systemUTC());
        svc = new ControlPlaneService(tx, new JdbcControlPlaneRepository(app), audit, clock, new ImpersonationPolicy(10, 30, 120, Set.of("admin")));
        mvc = MockMvcBuilders.standaloneSetup(new ControlPlaneController(svc, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new ControlPlaneProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext platform() { return new TenantContext("ten_cp", Set.of("*"), "u-platform", Set.of("platform_admin"), false); }

    private static String call(TenantContext who, String url, int expected) throws Exception {
        MockHttpServletRequestBuilder r = get(url);
        TenantContextHolder.set(who);
        try {
            return mvc.perform(r).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        } finally {
            TenantContextHolder.clear();
        }
    }

    @Test
    void usageCountsPerMonthAndModuleFromExistingMeteringOnly() throws Exception {
        var u = svc.usage(platform(), "ten_a", "2026-10", "2026-11");
        assertThat(u.items()).extracting(i -> i.month() + "|" + i.source() + "|" + i.module() + "|" + i.count())
                .containsExactly("2026-10|domain_events|patient_access|1", "2026-11|api_calls|clinical-records|1", "2026-11|domain_events|patient_access|1");
        assertThat(svc.usage(platform(), "ten_b", "2026-11", "2026-11").items()).extracting(i -> i.module()).containsExactly("revenue_cycle");
        String json = call(platform(), "/api/v1/platform/control-plane/tenants/ten_a/usage?from=2026-01&to=2026-12", 200);
        assertThat(json).contains("patient_access").doesNotContain(PHI_NAME).doesNotContain(PHI_AGG).doesNotContain("k1").doesNotContain("c1\"");
    }

    @Test
    void usageWindowIsValidatedAndBoundedTo24Months() throws Exception {
        assertThat(fail(() -> svc.usage(platform(), "ten_a", "2024-01", "2026-01")).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.usage(platform(), "ten_a", "2024-12", "2026-11").items()).isNotEmpty();
        assertThat(fail(() -> svc.usage(platform(), "ten_a", "2026-11", "2026-10")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.usage(platform(), "ten_a", "2026-13", null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.usage(platform(), "ten_zz", "2026-11", null)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.usage(platform(), "ten_a", null, null).from()).isEqualTo("2026-11");
        call(platform(), "/api/v1/platform/control-plane/tenants/ten_a/usage?from=2020-01&to=2026-01", 400);
        call(platform(), "/api/v1/platform/control-plane/tenants/ten_missing/health", 404);
    }

    @Test
    void onlyPlatformAdminAndATenantAdminCannotReadAnotherTenant() throws Exception {
        for (String role : List.of("admin", "saas_admin", "clinician", "system")) {
            var c = new TenantContext("ten_a", Set.of("*"), "u-" + role, Set.of(role), true);
            assertThat(fail(() -> svc.usage(c, "ten_b", null, null)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.health(c, "ten_b")).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.health(c, "ten_a")).kind()).as(role + " own tenant too").isEqualTo(Kind.FORBIDDEN);
            call(c, "/api/v1/platform/control-plane/tenants/ten_b/usage", 403);
            call(c, "/api/v1/platform/control-plane/tenants/ten_b/health", 403);
        }
        // tenant B has no api.platform_admin flag: 404 before any role check
        call(new TenantContext("ten_b", Set.of("*"), "u-b", Set.of("platform_admin"), true), "/api/v1/platform/control-plane/tenants/ten_a/health", 404);
        // the app role itself gained no cross-tenant read: under tenant A it sees none of B's outbox/usage/verification rows and the functions fail closed without the actor
        var a = new TenantContext("ten_a", Set.of("*"), "u-a", Set.of("admin"), true);
        assertThat(tx.execute(a, () -> app.queryForObject("select count(*) from platform.outbox_events where tenant_id = 'ten_b'", Integer.class))).isZero();
        assertThat(tx.execute(a, () -> app.queryForObject("select count(*) from platform.audit_chain_verifications where tenant_id <> 'ten_a'", Integer.class))).isZero();
        assertThatThrownBy(() -> tx.execute(a, () -> app.queryForList("select * from platform.cp_tenant_health('ten_b')"))).hasStackTraceContaining("without a verified platform actor");
        assertThatThrownBy(() -> tx.execute(a, () -> app.queryForList("select * from platform.cp_tenant_usage('ten_b', now() - interval '1 month', now())")))
                .hasStackTraceContaining("without a verified platform actor");
        assertThat(owner.queryForObject("select count(*) from information_schema.role_table_grants where grantee = 'opes_app' and table_name = 'audit_chain_verifications' "
                + "and privilege_type not in ('SELECT', 'INSERT')", Integer.class)).isZero();
    }

    private static AuditChainVerifyJob job(SimpleMeterRegistry reg) {
        return new AuditChainVerifyJob(audit, new JdbcAuditVerificationLog(tx, app), new MicrometerOpesMetrics(reg), clock, Duration.ofHours(24));
    }

    private static double count(SimpleMeterRegistry reg, String outcome) { return reg.get("opes.audit.verifications").tag("outcome", outcome).counter().count(); }

    @Test
    void verifyJobRecordsIntactThenBrokenAfterTamperRespectsTheIntervalAndMovesTheMetric() throws Exception {
        var writer = new TenantContext("ten_b", Set.of("*"), "u-writer", Set.of("clinician"), false);
        audit.record(writer, null, "CREATE_PATIENT", "p-1", "first entry", null);
        audit.record(writer, null, "UPDATE_PATIENT", "p-1", "second entry", null);
        audit.record(writer, null, "UPDATE_PATIENT", "p-1", "third entry", null);
        SimpleMeterRegistry reg = new SimpleMeterRegistry();
        var j = job(reg);
        var runner = new TenantJobRunner(() -> List.of("ten_b"), List.of(j));
        clock.now = Instant.parse("2026-11-14T10:00:00Z");
        runner.runOnce();
        var rows = owner.queryForList("select chain, outcome, intact, entries_checked, first_broken_seq from platform.audit_chain_verifications where tenant_id = 'ten_b' order by chain desc");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("chain", "tenant").containsEntry("outcome", "intact").containsEntry("intact", true).containsEntry("entries_checked", 3L);
        assertThat(rows.get(1)).containsEntry("chain", "platform").containsEntry("intact", true).containsEntry("entries_checked", 0L);
        assertThat(count(reg, "intact")).isEqualTo(2.0);

        // tamper as the OWNER (test only): the append-only trigger is bypassed for one statement
        owner.execute("ALTER TABLE governance.audit_entry DISABLE TRIGGER audit_entry_no_update_delete");
        owner.update("update governance.audit_entry set details = 'tampered' where tenant_id = 'ten_b' and chain = 'tenant' and seq = 2");
        owner.execute("ALTER TABLE governance.audit_entry ENABLE TRIGGER audit_entry_no_update_delete");

        clock.now = Instant.parse("2026-11-15T09:00:00Z");   // 23 h later: inside the interval, nothing runs
        assertThat(j.run(sys("ten_b"))).isZero();
        assertThat(owner.queryForObject("select count(*) from platform.audit_chain_verifications where tenant_id = 'ten_b'", Integer.class)).isEqualTo(2);

        clock.now = Instant.parse("2026-11-15T10:00:01Z");   // interval elapsed
        assertThat(j.run(sys("ten_b"))).isEqualTo(2);
        var latest = owner.queryForMap("select outcome, intact, first_broken_seq from platform.audit_chain_verifications where tenant_id = 'ten_b' and chain = 'tenant' order by verified_at desc limit 1");
        assertThat(latest).containsEntry("outcome", "broken").containsEntry("intact", false).containsEntry("first_broken_seq", 2L);
        assertThat(count(reg, "broken")).isEqualTo(1.0);
        assertThat(count(reg, "intact")).isEqualTo(3.0);
        assertThat(reg.get("opes.audit.verifications").meters()).allSatisfy(m -> assertThat(m.getId().getTags()).extracting(t -> t.getKey()).containsOnly("outcome"));

        // health of B shows the latest result; ids/counts/times only
        var h = svc.health(platform(), "ten_b");
        assertThat(h.auditChains()).extracting(c -> c.chain() + ":" + c.outcome()).containsExactly("tenant:broken", "platform:intact");
        assertThat(h.outboxUnpublished()).isEqualTo(1);
        String json = call(platform(), "/api/v1/platform/control-plane/tenants/ten_b/health", 200);
        assertThat(json).contains("\"firstBrokenSeq\":2").doesNotContain("tampered").doesNotContain("entry").doesNotContain("p-1").doesNotContain("inv-1");

        // the result log is append-only for the app role
        assertThatThrownBy(() -> tx.execute(sys("ten_b"), () -> app.update("delete from platform.audit_chain_verifications"))).hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> tx.execute(sys("ten_b"), () -> app.update("update platform.audit_chain_verifications set intact = true"))).hasStackTraceContaining("permission denied");
    }

    @Test
    void healthOfATenantWithSyncAndOutboxButNeverVerified() throws Exception {
        clock.now = Instant.parse("2026-11-14T10:00:00Z");
        var h = svc.health(platform(), "ten_a");
        assertThat(h.lastSyncPushAt()).isEqualTo(Instant.parse("2026-11-13T07:00:00Z"));
        assertThat(h.outboxUnpublished()).isEqualTo(2);
        assertThat(h.outboxOldestUnpublishedAt()).isEqualTo(Instant.parse("2026-10-03T08:00:00Z"));
        assertThat(h.outboxOldestUnpublishedAgeSeconds()).isEqualTo(Duration.between(Instant.parse("2026-10-03T08:00:00Z"), clock.now).getSeconds());
        assertThat(h.auditChains()).extracting(c -> c.chain()).containsExactly("tenant", "platform");
        String json = call(platform(), "/api/v1/platform/control-plane/tenants/ten_a/health", 200);
        assertThat(json).doesNotContain(PHI_NAME).doesNotContain(PHI_AGG).doesNotContain("APPLIED").doesNotContain("op-1");
        assertThat(Map.of("k", json).get("k")).contains("\"tenantId\":\"ten_a\"");
    }

    private static TenantContext sys(String tenant) {
        return new TenantContext(tenant, Set.of(TenantContext.ALL_FACILITIES), TenantJobRunner.SYSTEM_ACTOR, Set.of(TenantJobRunner.SYSTEM_ROLE), false);
    }

    private static ControlPlaneException fail(Runnable r) {
        try { r.run(); } catch (ControlPlaneException e) { return e; }
        throw new AssertionError("expected ControlPlaneException");
    }
}
