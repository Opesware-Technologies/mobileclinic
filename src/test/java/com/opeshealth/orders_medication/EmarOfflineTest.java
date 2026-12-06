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
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_m' || g, 'M' || g FROM generate_series(1, 8) g");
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
    void aReceiptMatchesTheActorKeyAndOriginalBedsideIntent() {
        var doc = ctx("ten_m5", "clinician", "doc");
        var nurse = ctx("ten_m5", "ward_nurse", "nurse");
        String key = java.util.UUID.randomUUID().toString();
        String otherKey = java.util.UUID.randomUUID().toString();
        Instant at = Instant.now();
        var task = svc.createOrder(doc, order("a5", null, at, false), "order").tasks().get(0);
        var clinical = ok("a5");
        var done = svc.administer(nurse, task.id(), clinical, key, new Timing(at, at, false));
        var firstReceipt = svc.receipt(nurse, task.id());
        var retry = new Timing(at, at.plusSeconds(12), true);
        assertThat(svc.administer(nurse, task.id(), clinical, key, retry)).isEqualTo(done);

        var changed = new Presented(clinical.identificationMethod(), null, "p1", clinical.identificationOverrideReason(), true, null,
                clinical.productOverrideReason(), "a5", new BigDecimal("250"), "MG", "ORAL", null, null, null);
        assertThat(fail(() -> svc.administer(nurse, task.id(), changed, key, retry)).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.administer(nurse, task.id(), changed, otherKey, retry)).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.administer(nurse, task.id(), clinical, otherKey, retry)).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.administer(nurse, task.id(), clinical, key, new Timing(at.plusSeconds(1), at, false))).kind())
                .isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        var revoked = new TenantContext("ten_m5", Set.of("different-facility"), "nurse", Set.of("ward_nurse"), false);
        assertThat(fail(() -> svc.administer(revoked, task.id(), clinical, key, retry)).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> svc.administer(ctx("ten_m5", "patient", "nurse"), task.id(), clinical, key, retry)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(svc.receipt(nurse, task.id())).isEqualTo(firstReceipt);
        assertThat(svc.tasks(nurse, "p1", "given", null, 10)).containsExactly(done);
    }

    @Test
    void aNotGivenReceiptCannotValidateAnotherTaskOrAnAmendedDecision() {
        var doc = ctx("ten_m6", "clinician", "doc");
        var nurse = ctx("ten_m6", "triage_nurse", "nurse");
        Instant at = Instant.now();
        var task = svc.createOrder(doc, order("a6", null, at, false), "order-1").tasks().get(0);
        var other = svc.createOrder(doc, order("b6", null, at, false), "order-2").tasks().get(0);
        String key = java.util.UUID.randomUUID().toString();
        var online = new Timing(at, at, false);
        var replay = new Timing(at, at.plusSeconds(10), true);
        var done = svc.notGiven(nurse, task.id(), null, "clinical_hold", "original note", key, online);
        assertThat(svc.notGiven(nurse, task.id(), "held", "clinical_hold", "original note", key, replay)).isEqualTo(done);
        assertThat(fail(() -> svc.notGiven(nurse, task.id(), null, "clinical_hold", "amended note", key, replay)).kind())
                .isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.notGiven(nurse, task.id(), null, "clinical_hold", "original note", java.util.UUID.randomUUID().toString(), replay)).kind())
                .isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.administer(nurse, task.id(), ok("a6"), key, replay)).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.notGiven(nurse, other.id(), null, "clinical_hold", "original note", key, replay)).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(svc.tasks(nurse, "p1", "scheduled", null, 10)).extracting("id").containsExactly(other.id());
        assertThat(svc.tasks(nurse, "p1", "held", null, 10)).extracting("reasonNote").containsExactly("original note");
    }

    @Test
    void historicalTaskWithoutKeyBindingRequiresReconciliationAndKeepsItsReceipt() {
        var doc = ctx("ten_m7", "clinician", "doc");
        var nurse = ctx("ten_m7", "triage_nurse", "nurse");
        var task = svc.createOrder(doc, order("a7", null, Instant.now(), false), "order").tasks().get(0);
        var done = svc.administer(nurse, task.id(), ok("a7"), null);
        var receipt = svc.receipt(nurse, task.id()).orElseThrow();
        assertThat(fail(() -> svc.administer(nurse, task.id(), ok("a7"), java.util.UUID.randomUUID().toString())).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(svc.receipt(nurse, task.id())).contains(receipt);
        assertThat(svc.tasks(nurse, "p1", "given", null, 10)).containsExactly(done);
    }

    @Test
    void concurrentRetriesReturnTheOneCommittedDecision() throws Exception {
        var doc = ctx("ten_m8", "clinician", "doc");
        var nurse = ctx("ten_m8", "ward_nurse", "nurse");
        var task = svc.createOrder(doc, order("a8", null, Instant.now(), false), "order").tasks().get(0);
        String key = java.util.UUID.randomUUID().toString();
        var start = new java.util.concurrent.CyclicBarrier(2);
        java.util.concurrent.Callable<String> retry = () -> {
            start.await(10, java.util.concurrent.TimeUnit.SECONDS);
            return svc.administer(nurse, task.id(), ok("a8"), key).id();
        };
        try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(retry);
            var second = executor.submit(retry);
            assertThat(first.get(15, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(task.id());
            assertThat(second.get(15, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(task.id());
        }
        assertThat(svc.tasks(nurse, "p1", "given", null, 10)).extracting("id").containsExactly(task.id());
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
