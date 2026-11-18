package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.orders_medication.application.EmarService;
import com.opeshealth.orders_medication.application.EmarService.*;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.infrastructure.JdbcEmarRepository;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** eMAR (module 19): five rights, windows, not-given reasons, high-alert double check. Synthetic data, real PostgreSQL as the NOBYPASSRLS app role. */
class EmarTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static EmarService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(EmarTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE em_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_m' || g, 'M' || g FROM generate_series(1, 4) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("em_login", "postgres"), "em_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new EmarService(tx, new JdbcEmarRepository(app), (ctx, id) -> Optional.of(new PatientRef(id, "f1")), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String t, String role, String actor) { return new TenantContext(t, Set.of("*"), actor, Set.of(role), false); }
    private static StockException fail(Runnable r) { try { r.run(); } catch (StockException e) { return e; } throw new AssertionError("expected StockException"); }
    private static OrderInput order(String code, String cls, Instant at, boolean tc) { return new OrderInput("p1", code, "Drug", cls, new BigDecimal("500"), "mg", "oral", tc, List.of(at)); }
    private static Presented ok(String code) { return new Presented("p1", code, new BigDecimal("500.0"), "MG", "ORAL", null, null); }

    @Test
    void fiveRightsAreCheckedByTheServer() {
        var doc = ctx("ten_m1", "clinician", "doc");
        var nurse = ctx("ten_m1", "triage_nurse", "nurse1");
        var r = svc.createOrder(doc, order("amox500", null, Instant.now(), false), "o1");
        var task = r.tasks().get(0);
        assertThat(fail(() -> svc.administer(nurse, task.id(), new Presented("other", "amox500", new BigDecimal("500"), "mg", "oral", null, null), "a")).getMessage()).contains("patient");
        assertThat(fail(() -> svc.administer(nurse, task.id(), new Presented("p1", "wrong", new BigDecimal("250"), "mg", "iv", null, null), "a")).getMessage()).contains("drug, dose, route");
        assertThat(svc.tasks(nurse, "p1", "scheduled", null, 10)).hasSize(1);      // nothing recorded by failed checks
        var done = svc.administer(nurse, task.id(), ok("AMOX500"), "a1");
        assertThat(done.status()).isEqualTo("given");
        assertThat(done.withinWindow()).isTrue();
        assertThat(fail(() -> svc.administer(ctx("ten_m1", "triage_nurse", "nurse2"), task.id(), ok("amox500"), "a2")).kind()).isEqualTo(Kind.CONFLICT);
        assertThatThrownBy(() -> tx.execute(nurse, () -> app.update("update orders_medication.emar_administration set status = 'scheduled'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(nurse, () -> app.update("delete from orders_medication.emar_administration"))).isInstanceOf(Exception.class);
    }

    @Test
    void windowIsConfigurableAndLateNeedsAReason() {
        var admin = ctx("ten_m2", "admin", "adm");
        var late = Instant.now().minus(3, ChronoUnit.HOURS);
        var t1 = svc.createOrder(admin, order("c1", null, late, false), "o").tasks().get(0);
        assertThat(fail(() -> svc.administer(admin, t1.id(), ok("c1"), "k")).getMessage()).contains("time");
        var d = svc.administer(admin, t1.id(), new Presented("p1", "c1", new BigDecimal("500"), "mg", "oral", null, "ward emergency"), "k");
        assertThat(d.withinWindow()).isFalse();
        assertThat(svc.config(admin).windowMinutes()).isEqualTo(60);
        assertThat(svc.config(admin).configured()).isFalse();
        var cfg = svc.putConfig(admin, 0, 240, 30);
        assertThat(fail(() -> svc.putConfig(admin, 0, 10, 10)).kind()).isEqualTo(Kind.PRECONDITION_FAILED);
        assertThat(cfg.version()).isEqualTo(1);
        var t2 = svc.createOrder(admin, order("c2", null, late, false), "o2").tasks().get(0);
        assertThat(svc.administer(admin, t2.id(), ok("c2"), "k2").withinWindow()).isTrue();   // 3h is inside the configured 240 min
    }

    @Test
    void notGivenNeedsReasonAndHighAlertNeedsDifferentSecondChecker() {
        var admin = ctx("ten_m3", "admin", "adm");
        var nurse = ctx("ten_m3", "triage_nurse", "n1");
        var t = svc.createOrder(admin, order("ins1", "insulin, subcutaneous and IV", Instant.now(), true), "o").tasks().get(0);
        assertThat(fail(() -> svc.notGiven(nurse, t.id(), "held", null, null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.notGiven(nurse, t.id(), "given", "other", "x")).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.administer(nurse, t.id(), ok("ins1"), "k").status()).isEqualTo("given");   // list not yet loaded: no double check
        assertThat(svc.importIsmp(admin)).isGreaterThan(20);
        assertThat(svc.importIsmp(admin)).isZero();
        var t2 = svc.createOrder(admin, order("ins1", "Insulin, subcutaneous and IV", Instant.now(), true), "o2").tasks().get(0);
        assertThat(fail(() -> svc.administer(nurse, t2.id(), ok("ins1"), "k2")).getMessage()).contains("double check");
        assertThat(fail(() -> svc.administer(nurse, t2.id(), new Presented("p1", "ins1", new BigDecimal("500"), "mg", "oral", "n1", null), "k2")).getMessage()).contains("different person");
        assertThat(svc.administer(nurse, t2.id(), new Presented("p1", "ins1", new BigDecimal("500"), "mg", "oral", "n2", null), "k2").secondChecker()).isEqualTo("n2");
        var t3 = svc.createOrder(admin, order("para", null, Instant.now(), false), "o3").tasks().get(0);
        assertThat(svc.notGiven(nurse, t3.id(), "refused", "patient_refused", null).status()).isEqualTo("refused");
        assertThat(fail(() -> svc.createOrder(nurse, order("x", null, Instant.now(), false), "o4")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(svc.tasks(ctx("ten_m1", "admin", "z"), null, null, null, 50)).extracting(a -> a.orderId()).doesNotContain(t3.orderId());   // tenant isolation
    }

    @Test
    void newerOrderTasksAreNotHiddenByOlderTasksOfTheSamePatient() {
        var admin = ctx("ten_m4", "admin", "adm");
        for (int o = 0; o < 3; o++) {
            final int base = o * 200;
            svc.createOrder(admin, new OrderInput("p1", "old" + o, "Drug", null, new BigDecimal("500"), "mg", "oral", false,
                    java.util.stream.IntStream.range(0, 200).mapToObj(i -> Instant.parse("2030-01-01T00:00:00Z").plusSeconds(60L * (base + i))).toList()), "big" + o);
        }
        var newer = svc.createOrder(admin, order("new1", null, Instant.parse("2031-01-01T00:00:00Z"), false), "newer");
        assertThat(newer.tasks()).hasSize(1);
        assertThat(svc.order(admin, newer.order().id()).tasks()).hasSize(1);
    }
}
