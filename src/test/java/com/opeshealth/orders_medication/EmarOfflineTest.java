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
import com.opeshealth.platform.infrastructure.push.JdbcNotificationSources;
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

/** eMAR offline integrity (C-05/C-06/C-08): event time vs received time, clock skew, max offline age, not-given replay, offline reviews. Synthetic data, real PostgreSQL as the NOBYPASSRLS app role. */
class EmarOfflineTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static EmarService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(EmarOfflineTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE emo_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_m' || g, 'M' || g FROM generate_series(1, 4) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("emo_login", "postgres"), "emo_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new EmarService(tx, new JdbcEmarRepository(app), (ctx, id) -> Optional.of(new PatientRef(id, "f1")), new JdbcIdempotencyKeys(app), Clock.systemUTC()).withOfflinePolicy(java.time.Duration.ofMinutes(720), java.time.Duration.ofMinutes(5));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String t, String role, String actor) { return new TenantContext(t, Set.of("*"), actor, Set.of(role), false); }
    private static StockException fail(Runnable r) { try { r.run(); } catch (StockException e) { return e; } throw new AssertionError("expected StockException"); }
    private static OrderInput order(String code, String cls, Instant at, boolean tc) { return new OrderInput("p1", code, "Drug", cls, new BigDecimal("500"), "mg", "oral", tc, List.of(at)); }
    private static Presented ok(String code) { return new Presented("manual_override", null, "p1", "offline test: no band", true, null, "offline test: no pack scan", code, new BigDecimal("500.0"), "MG", "ORAL", null, null, null); }

    @Test
    void windowIsJudgedAgainstBedsideEventTimeAndBothTimesAreStored() {
        var doc = ctx("ten_m1", "clinician", "doc");
        var nurse = ctx("ten_m1", "triage_nurse", "nurse1");
        Instant scheduled = Instant.now().minus(4, ChronoUnit.HOURS);
        var task = svc.createOrder(doc, order("amox500", null, scheduled, false), "o1").tasks().get(0);
        Instant given = scheduled.plus(10, ChronoUnit.MINUTES);   // given on time, synced 4h later
        var done = svc.administer(nurse, task.id(), ok("amox500"), "a1", new Timing(given, Instant.now(), true));
        assertThat(done.withinWindow()).isTrue();
        assertThat(done.administeredAt()).isEqualTo(given.truncatedTo(ChronoUnit.MICROS));
        var r = svc.receipt(nurse, task.id()).orElseThrow();
        assertThat(r.recordedOffline()).isTrue();
        assertThat(r.clockSkewFlagged()).isFalse();
        assertThat(r.receivedAt()).isAfter(given.plus(3, ChronoUnit.HOURS));
        // replay of the same queued write (same key, same nurse) is idempotent
        assertThat(svc.administer(nurse, task.id(), ok("amox500"), "a1", new Timing(given, Instant.now(), true)).id()).isEqualTo(done.id());
        // a second nurse giving the same dose gets a conflict (409) - surfaced on the device as a resolution screen
        assertThat(fail(() -> svc.administer(ctx("ten_m1", "triage_nurse", "nurse2"), task.id(), ok("amox500"), "x", new Timing(given, Instant.now(), true))).kind()).isEqualTo(Kind.CONFLICT);
    }

    @Test
    void deviceClockSkewIsFlaggedAndCorrected() {
        var doc = ctx("ten_m2", "clinician", "doc");
        var nurse = ctx("ten_m2", "triage_nurse", "n");
        Instant now = Instant.now();
        var task = svc.createOrder(doc, order("c1", null, now, false), "o").tasks().get(0);
        // device clock is 2h behind: it says the dose was given "2h ago" and that it is sending "2h ago"
        var d = svc.administer(nurse, task.id(), ok("c1"), "k", new Timing(now.minus(2, ChronoUnit.HOURS), now.minus(2, ChronoUnit.HOURS), true));
        assertThat(d.withinWindow()).isTrue();   // corrected by the measured skew
        var r = svc.receipt(nurse, task.id()).orElseThrow();
        assertThat(r.clockSkewFlagged()).isTrue();
        assertThat(r.deviceClockSkewSeconds()).isBetween(7190L, 7300L);
    }

    @Test
    void futureEventsAndRecordsOlderThanTheMaxOfflineAgeAreRefused() {
        var doc = ctx("ten_m3", "clinician", "doc");
        var nurse = ctx("ten_m3", "triage_nurse", "n");
        Instant now = Instant.now();
        var t1 = svc.createOrder(doc, order("c1", null, now, false), "o1").tasks().get(0);
        assertThat(fail(() -> svc.administer(nurse, t1.id(), ok("c1"), "k", new Timing(now.plus(1, ChronoUnit.HOURS), now, true))).kind()).isEqualTo(Kind.INVALID);
        var t2 = svc.createOrder(doc, order("c2", null, now.minus(13, ChronoUnit.HOURS), false), "o2").tasks().get(0);
        assertThat(fail(() -> svc.administer(nurse, t2.id(), ok("c2"), "k2", new Timing(now.minus(13, ChronoUnit.HOURS), now, true))).getMessage()).contains("maximum offline age");
        assertThat(svc.tasks(nurse, "p1", "scheduled", null, 10)).hasSize(2);   // nothing recorded
    }

    @Test
    void notGivenDerivesStatusIsIdempotentAndKeepsEventTime() {
        var doc = ctx("ten_m4", "clinician", "doc");
        var nurse = ctx("ten_m4", "triage_nurse", "n");
        Instant now = Instant.now();
        var t = svc.createOrder(doc, order("c1", null, now, false), "o").tasks().get(0);
        Instant at = now.minus(30, ChronoUnit.MINUTES);
        var d = svc.notGiven(nurse, t.id(), null, "clinical_hold", null, "ng1", new Timing(at, now, true));
        assertThat(d.status()).isEqualTo("held");
        assertThat(d.administeredAt()).isEqualTo(at.truncatedTo(ChronoUnit.MICROS));
        assertThat(svc.notGiven(nurse, t.id(), null, "clinical_hold", null, "ng1", new Timing(at, now, true)).id()).isEqualTo(t.id());   // replay
        assertThat(fail(() -> svc.notGiven(ctx("ten_m4", "triage_nurse", "n2"), t.id(), null, "patient_refused", null, "x", Timing.NONE)).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(EmarService.statusFor("patient_refused")).isEqualTo("refused");
        assertThat(EmarService.statusFor("drug_unavailable")).isEqualTo("omitted");
    }

    @Test
    void refusedOfflineWritesAreRecordedForReviewAndNotifySupervisors() {
        var doc = ctx("ten_m4", "clinician", "doc");
        var nurse = ctx("ten_m4", "triage_nurse", "n");
        var t = svc.createOrder(doc, order("c9", null, Instant.now(), false), "o9").tasks().get(0);
        assertThat(fail(() -> svc.reportOfflineReview(nurse, new OfflineReviewInput(t.id(), "emar_administer", "q1", 409, "already given", "other", " ", null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.reportOfflineReview(ctx("ten_m4", "patient", "p"), new OfflineReviewInput(t.id(), "emar_administer", "q1", 409, "x", "documented_elsewhere", null, null))).kind()).isEqualTo(Kind.FORBIDDEN);
        var r = svc.reportOfflineReview(nurse, new OfflineReviewInput(t.id(), "emar_administer", "q1", 409, "task is already given", "documented_elsewhere", "paper MAR", Instant.now()));
        assertThat(r.facilityId()).isEqualTo("f1");
        assertThat(svc.reportOfflineReview(nurse, new OfflineReviewInput(t.id(), "emar_administer", "q1", 409, "x", "documented_elsewhere", null, null)).id()).isEqualTo(r.id());   // idempotent
        var items = tx.execute(nurse, () -> new JdbcNotificationSources(app).after("ten_m4", "emar_offline_review", null, null, 10, Instant.now()));
        assertThat(items).hasSize(1);
        assertThat(items.get(0).signals().get(0).messageKey()).isEqualTo("medication.offline_write_refused");
        assertThatThrownBy(() -> tx.execute(nurse, () -> app.update("delete from orders_medication.emar_offline_review"))).isInstanceOf(Exception.class);
        assertThat(tx.execute(ctx("ten_m1", "admin", "a"), () -> app.queryForObject("select count(*) from orders_medication.emar_offline_review", Long.class))).isZero();   // RLS
    }
}
