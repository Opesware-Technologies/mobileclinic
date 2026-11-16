package com.opeshealth.control_plane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.control_plane.application.ControlPlaneException;
import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.SubscriptionPaymentService;
import com.opeshealth.control_plane.application.SubscriptionPaymentService.PaymentInput;
import com.opeshealth.control_plane.infrastructure.JdbcControlPlaneRepository;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.infrastructure.JdbcAuditRepository;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** D1450-D1452: subscription payment records on real PostgreSQL as the NOBYPASSRLS app role: role gate, idempotency, insert-only, order, audit text parity. */
class SubscriptionPaymentTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static SubscriptionPaymentService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(SubscriptionPaymentTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sp_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_cp', 'Control plane home'), ('ten_x', 'Existing X'), ('ten_long', 'L' || repeat('n', 199))");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sp_login", "postgres"), "sp_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new SubscriptionPaymentService(tx, new JdbcControlPlaneRepository(app), new AuditService(tx, new JdbcAuditRepository(app), Clock.systemUTC()));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext platform() { return new TenantContext("ten_cp", Set.of("*"), "u-platform", Set.of("platform_admin"), true); }
    private static TenantContext other() { return new TenantContext("ten_cp", Set.of("*"), "u-doc", Set.of("doctor"), true); }
    private static PaymentInput pay(String plan, long amount) { return new PaymentInput(plan, amount, "XAF", "mobile_money"); }

    @Test
    void tenantNameUpTo200CharactersCanBeRecorded() {
        var r = svc.record(platform(), "ten_long", pay("plan-long", 1), "k-long");
        assertThat(r.hospitalName()).hasSize(200);
    }

    @Test
    void recordsListsNewestFirstAndIsIdempotent() {
        var a = svc.record(platform(), "ten_x", pay("plan-a", 1000), "k-1");
        var again = svc.record(platform(), "ten_x", pay("plan-a", 1000), "k-1");
        assertThat(again.id()).isEqualTo(a.id());
        var b = svc.record(platform(), "ten_x", pay("plan-b", 0), "k-2");
        assertThat(svc.list(platform(), "ten_x", 10)).extracting("id").containsExactly(b.id(), a.id());
        assertThat(svc.list(platform(), null, 10)).hasSize(2);
        assertThat(a.hospitalName()).isEqualTo("Existing X");
        assertThat(owner.queryForObject("select count(*) from platform.cp_subscription_payment", Integer.class)).isEqualTo(2);
        // a replay is not audited a second time; the first use carries the TypeScript audit text
        assertThat(owner.queryForList("select details from governance.audit_entry where details like 'Platform SaaS subscription paid%'", String.class))
                .containsExactlyInAnyOrder("Platform SaaS subscription paid: Existing X (plan-a - 1000 XAF via mobile_money)", "Platform SaaS subscription paid: Existing X (plan-b - 0 XAF via mobile_money)");
    }

    @Test
    void sameKeyWithDifferentBodyConflictsAndBadInputIsRefused() {
        svc.record(platform(), "ten_x", pay("plan-c", 5), "k-3");
        assertThat(fail(() -> svc.record(platform(), "ten_x", pay("plan-c", 6), "k-3")).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.record(platform(), "ten_x", pay("plan-c", 5), null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(platform(), "ten_x", pay("plan-c", -1), "k-4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(platform(), "ten_x", new PaymentInput("p", 1L, "xaf1", "m"), "k-5")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(platform(), "ten_missing", pay("p", 1), "k-6")).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void roleIsCheckedFirstAndTheTableIsUnreachableDirectly() {
        assertThat(fail(() -> svc.record(other(), "not a tenant!", null, null)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.list(other(), null, 5)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> app.queryForList("select * from platform.cp_subscription_payment")).hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> app.queryForList("select * from platform.cp_list_subscription_payments(null, null, 5)")).hasStackTraceContaining("without a verified platform actor");
    }

    private static ControlPlaneException fail(Runnable r) {
        try { r.run(); } catch (ControlPlaneException e) { return e; }
        throw new AssertionError("expected ControlPlaneException");
    }
}
