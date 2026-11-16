package com.opeshealth.revenue_cycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.application.GeneralLedgerService;
import com.opeshealth.revenue_cycle.application.GeneralLedgerService.Line;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.infrastructure.JdbcGeneralLedgerRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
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

/** Module 55 on real PostgreSQL as the NOBYPASSRLS app role. Account codes and amounts are synthetic test values, not accounting advice. */
class GeneralLedgerTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static GeneralLedgerService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(GeneralLedgerTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE gl_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_g1', 'G1'), ('ten_g2', 'G2'), ('ten_g3', 'G3'), ('ten_g4', 'G4')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("gl_login", "postgres"), "gl_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new GeneralLedgerService(tx, new JdbcGeneralLedgerRepository(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String actor) { return new TenantContext(tenant, Set.of("*"), actor, Set.of(role), false); }
    private static void kind(Runnable r, Kind k) { assertThatThrownBy(r::run).isInstanceOfSatisfying(RevenueException.class, e -> assertThat(e.kind()).isEqualTo(k)); }

    @Test
    void chartIsEmptyUntilTheClinicEntersIt() {
        var admin = ctx("ten_g1", "admin", "a");
        assertThat(svc.accounts(admin, null, 50).items()).isEmpty();
        svc.createAccount(admin, "T-1", "Test cash", "asset", "ka");
        assertThat(svc.createAccount(admin, "T-1", "Test cash", "asset", "ka").code()).isEqualTo("T-1");   // idempotent replay
        kind(() -> svc.createAccount(admin, "T-1", "Other", "asset", "kb"), Kind.INVALID);                  // duplicate code
        assertThat(svc.accounts(ctx("ten_g3", "admin", "a"), null, 50).items()).isEmpty();                  // tenant isolation
        kind(() -> svc.createAccount(ctx("ten_g1", "clinician", "c"), "T-9", "x", "asset", "kc"), Kind.FORBIDDEN);
    }

    @Test
    void entriesMustBalanceNeedASecondPersonAndAreAppendOnlyOncePosted() {
        var maker = ctx("ten_g2", "admin", "maker");
        var checker = ctx("ten_g2", "admin", "checker");
        svc.createAccount(maker, "A-1", "Test A", "asset", "k1");
        svc.createAccount(maker, "R-1", "Test R", "revenue", "k2");
        var d = LocalDate.of(2026, 1, 15);
        kind(() -> svc.propose(maker, d, "unbalanced", List.of(new Line("A-1", "debit", 100), new Line("R-1", "credit", 90)), "e0"), Kind.INVALID);
        kind(() -> svc.propose(maker, d, "unknown", List.of(new Line("A-1", "debit", 100), new Line("ZZ", "credit", 100)), "e0b"), Kind.INVALID);
        var e = svc.propose(maker, d, "ok", List.of(new Line("A-1", "debit", 100), new Line("R-1", "credit", 100)), "e1");
        assertThat(e.status()).isEqualTo("draft");
        assertThat(svc.propose(maker, d, "ok", List.of(new Line("A-1", "debit", 100), new Line("R-1", "credit", 100)), "e1").id()).isEqualTo(e.id());
        kind(() -> svc.approve(maker, e.id(), e.etag(), null), Kind.SEPARATION_OF_DUTIES);
        kind(() -> svc.approve(checker, e.id(), "\"stale\"", null), Kind.VERSION_CONFLICT);
        assertThat(svc.approve(checker, e.id(), e.etag(), "ok").status()).isEqualTo("approved");
        kind(() -> svc.approve(checker, e.id(), e.etag(), null), Kind.VERSION_CONFLICT);
        // posted entries: the database refuses edits and deletes even for the application role
        assertThatThrownBy(() -> raw("ten_g2", "delete from revenue_cycle.gl_entry where id = '" + e.id() + "'")).hasMessageContaining("permission denied");
        assertThatThrownBy(() -> raw("ten_g2", "update revenue_cycle.gl_entry set description = 'edited' where id = '" + e.id() + "'")).hasMessageContaining("permission denied");
        assertThatThrownBy(() -> raw("ten_g2", "insert into revenue_cycle.gl_entry (tenant_id, id, entry_date, description, lines, maker, made_at) values ('ten_g2','x',now(),'u','[{\"accountCode\":\"A-1\",\"side\":\"debit\",\"amount\":5}]','m',now())"))
                .hasMessageContaining("must balance");
    }

    private static void raw(String tenant, String sql) {
        app.execute((Connection c) -> {
            c.setAutoCommit(false);
            try (var st = c.createStatement()) {
                st.execute("select set_config('app.tenant_id', '" + tenant + "', true)");
                st.execute(sql);
                c.commit();
            } catch (java.sql.SQLException ex) {
                c.rollback();
                throw new RuntimeException(ex.getMessage(), ex);
            }
            return null;
        });
    }

    @Test
    void accountIdempotencyMaterialIsUnambiguous() {
        var admin = ctx("ten_g4", "admin", "a");
        svc.createAccount(admin, "A|B", "C", "asset", "kamb");
        kind(() -> svc.createAccount(admin, "A", "B|C", "asset", "kamb"), Kind.IDEMPOTENCY_CONFLICT);
    }

    @Test
    void replayOfAnAccountBeyondTheFirstListingPageStillReturnsIt() {
        var admin = ctx("ten_g4", "admin", "a");
        for (int i = 0; i < 205; i++) svc.createAccount(admin, String.format("P-%04d", i), "Test " + i, "asset", "kp" + i);
        var last = svc.createAccount(admin, "P-0204", "Test 204", "asset", "kp204");   // replay: sorted past the 200-row page
        assertThat(last.code()).isEqualTo("P-0204");
    }
}
