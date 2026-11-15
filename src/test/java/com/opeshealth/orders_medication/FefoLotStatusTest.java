package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.orders_medication.application.StockService.ReceiveInput;
import com.opeshealth.orders_medication.domain.Fefo;
import com.opeshealth.orders_medication.domain.Shortfall;
import com.opeshealth.orders_medication.domain.StockLot;
import com.opeshealth.orders_medication.domain.StockLot.Category;
import com.opeshealth.orders_medication.domain.StockLot.Form;
import com.opeshealth.orders_medication.domain.StockLot.Status;
import com.opeshealth.orders_medication.infrastructure.JdbcStockRepository;
import com.opeshealth.orders_medication.infrastructure.OutboxStockEvents;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * W2 / PR1 on real PostgreSQL as the NOBYPASSRLS application role: FEFO lot selection, the hard block on expired / recalled / quarantined lots, the pharmacist authorisation with a reason for a
 * non-FEFO choice, typed lot status with audited transitions, a lot with no expiry date quarantined, stock never negative, tenant isolation of the new table.
 */
class FefoLotStatusTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static StockService stock;
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();
    private static final LocalDate TODAY = LocalDate.now(java.time.ZoneOffset.UTC);

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(FefoLotStatusTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE fe_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_f' || g, 'F' || g FROM generate_series(1, 12) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("fe_login", "postgres"), "fe_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        stock = new StockService(tx, new JdbcStockRepository(app), new OutboxStockEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC())
                .withAudit((ctx, fac, action, id, details) -> AUDIT.add(ctx.tenantId() + "|" + action + "|" + id + "|" + details));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static ReceiveInput rec(String fac, String name, String batch, LocalDate expiry, int qty) {
        return new ReceiveInput(fac, name, "generic " + name, Category.ANTIMALARIAL, Form.TABLET, "strips", qty, 5, batch, expiry);
    }

    private static TenantContext rd(TenantContext c) { return new TenantContext(c.tenantId(), c.allowedFacilityIds(), "u-reader", Set.of("admin"), false); }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    private static void kind(Runnable r, Kind k) { assertThatThrownBy(r::run).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(k)); }

    // ---- pure rules ---------------------------------------------------------------------------------------------------------
    @Test
    void fefoPicksTheEarliestValidLotWithStockAndNeverBlockedOnes() {
        var early = new StockLot("a", "f", "M", "", Category.ANALGESIC, Form.TABLET, "u", 1, "b1", TODAY.plusDays(30), 5, 1);
        var late = new StockLot("b", "f", "M", "", Category.ANALGESIC, Form.TABLET, "u", 1, "b2", TODAY.plusDays(90), 5, 1);
        var expired = new StockLot("c", "f", "M", "", Category.ANALGESIC, Form.TABLET, "u", 1, "b3", TODAY.minusDays(1), 5, 1);
        var recalled = new StockLot("d", "f", "M", "", Category.ANALGESIC, Form.TABLET, "u", 1, "b4", TODAY.plusDays(5), 5, 1, Status.RECALLED);
        var quarantined = new StockLot("e", "f", "M", "", Category.ANALGESIC, Form.TABLET, "u", 1, "b5", null, 5, 1, Status.QUARANTINED);
        var empty = new StockLot("g", "f", "M", "", Category.ANALGESIC, Form.TABLET, "u", 1, "b6", TODAY.plusDays(2), 0, 1);
        assertThat(Fefo.order(List.of(late, expired, recalled, quarantined, empty, early), TODAY)).extracting(StockLot::id).containsExactly("a", "b");
        assertThat(Fefo.recommended(List.of(expired, recalled, quarantined), TODAY)).isEmpty();
        assertThat(expired.effectiveStatus(TODAY)).isEqualTo(Status.EXPIRED);
        assertThat(expired.blockReason(TODAY)).contains("expired");
        assertThat(early.blockReason(TODAY)).isNull();
        assertThat(StockLot.fefo(List.of(quarantined, late, early))).extracting(StockLot::id).containsExactly("a", "b", "e");   // no expiry date sorts last
        assertThatThrownBy(() -> new StockLot("x", "f", "M", "", Category.ANALGESIC, Form.TABLET, "u", 1, "b", null, 1, 1, Status.AVAILABLE)).isInstanceOf(StockLot.StockValidationException.class);
    }

    @Test
    void statusTransitionRulesAreTyped() {
        assertThat(Status.AVAILABLE.canMoveTo(Status.QUARANTINED)).isTrue();
        assertThat(Status.QUARANTINED.canMoveTo(Status.AVAILABLE)).isTrue();
        assertThat(Status.RECALLED.canMoveTo(Status.AVAILABLE)).isFalse();
        assertThat(Status.EXPIRED.canMoveTo(Status.QUARANTINED)).isFalse();
        assertThat(Status.AVAILABLE.canMoveTo(Status.AVAILABLE)).isFalse();
    }

    // ---- FEFO dispensing ----------------------------------------------------------------------------------------------------
    @Test
    void automaticDispenseTakesTheEarliestExpiringLotAndSpillsToTheNext() {
        TenantContext ph = ctx("ten_f1", "pharmacist", "*");
        StockLot late = stock.receive(ctx("ten_f1", "admin", "*"), rec("fac_1", "ACT", "L-LATE", TODAY.plusDays(400), 10), "k1");
        StockLot early = stock.receive(ctx("ten_f1", "admin", "*"), rec("fac_1", "ACT", "L-EARLY", TODAY.plusDays(20), 6), "k2");
        var d = stock.dispense(ph, "fac_1", late.id(), 9, "rx:1");   // the reference lot is the LATE one, FEFO still starts at the early lot
        assertThat(d.deducted()).isEqualTo(9);
        assertThat(d.lotId()).isEqualTo(early.id());
        assertThat(stock.get(rd(ph), early.id()).onHand()).isZero();
        assertThat(stock.get(rd(ph), late.id()).onHand()).isEqualTo(7);
        assertThat(stock.dispense(ph, "fac_1", late.id(), 9, "rx:1").replay()).isTrue();   // idempotent on the source key
        assertThat(stock.get(rd(ph), late.id()).onHand()).isEqualTo(7);
        var rec = stock.recommend(ph, early.id());
        assertThat(rec.recommended().id()).isEqualTo(late.id());   // the early lot is empty now
        var over = stock.dispense(ph, "fac_1", late.id(), 10, "rx:2");   // only 7 valid units left
        assertThat(over.deducted()).isEqualTo(7);
        assertThat(over.missing()).isEqualTo(3);
        assertThat(stock.shortfalls(rd(ph), Shortfall.Status.OPEN, null, 10).items()).hasSize(1);
        assertThat(count(ph, "select count(*) from orders_medication.stock_lot where on_hand < 0")).isZero();
    }

    @Test
    void expiredRecalledAndQuarantinedLotsAreNeverDispensedAutomatically() {
        TenantContext ph = ctx("ten_f2", "pharmacist", "*");
        TenantContext adm = ctx("ten_f2", "admin", "*");
        StockLot expired = stock.receive(adm, rec("fac_2", "Amox", "X-EXP", TODAY.minusDays(3), 10), "k1");
        StockLot good = stock.receive(adm, rec("fac_2", "Amox", "X-OK", TODAY.plusDays(200), 10), "k2");
        StockLot noExpiry = stock.receive(adm, rec("fac_2", "Amox", "X-NONE", null, 10), "k3");
        assertThat(noExpiry.status()).isEqualTo(Status.QUARANTINED);   // no expiry date: quarantined for review, never used silently
        assertThat(noExpiry.expiryDate()).isNull();
        var d = stock.dispense(ph, "fac_2", expired.id(), 4, "rx:a");
        assertThat(d.lotId()).isEqualTo(good.id());
        assertThat(stock.get(rd(ph), expired.id()).onHand()).isEqualTo(10);
        assertThat(stock.get(rd(ph), noExpiry.id()).onHand()).isEqualTo(10);
        assertThat(stock.get(rd(ph), expired.id()).effectiveStatus(TODAY)).isEqualTo(Status.EXPIRED);
        // the only valid lot is recalled: nothing can be dispensed, the whole quantity is a shortfall
        var rec = stock.get(rd(ph), good.id());
        stock.changeStatus(ph, good.id(), Status.RECALLED, "manufacturer recall notice", null, rec.version(), "rc1");
        var none = stock.dispense(ph, "fac_2", good.id(), 3, "rx:b");
        assertThat(none.deducted()).isZero();
        assertThat(none.missing()).isEqualTo(3);
        assertThat(stock.shortfalls(rd(ph), Shortfall.Status.OPEN, null, 10).items()).anyMatch(s -> s.reason().contains("no usable lot"));
    }

    @Test
    void chosenBlockedLotsAreRefusedForEveryoneIncludingThePharmacist() {
        TenantContext ph = ctx("ten_f3", "pharmacist", "*");
        TenantContext adm = ctx("ten_f3", "admin", "*");
        StockLot expired = stock.receive(adm, rec("fac_3", "Cipro", "C-EXP", TODAY.minusDays(1), 10), "k1");
        StockLot good = stock.receive(adm, rec("fac_3", "Cipro", "C-OK", TODAY.plusDays(100), 10), "k2");
        StockLot quarantined = stock.receive(adm, rec("fac_3", "Cipro", "C-Q", null, 10), "k3");
        kind(() -> stock.dispense(ph, "fac_3", good.id(), 1, "s1", expired.id(), "needed it"), Kind.LOT_BLOCKED);
        kind(() -> stock.dispense(ph, "fac_3", good.id(), 1, "s2", quarantined.id(), "needed it"), Kind.LOT_BLOCKED);
        kind(() -> stock.dispense(ph, "fac_3", good.id(), 1, "s3", expired.id(), null), Kind.LOT_BLOCKED);   // the block comes before the reason check
        kind(() -> stock.decrement(adm, expired.id(), 1, "m1"), Kind.LOT_BLOCKED);
        assertThat(stock.get(rd(ph), expired.id()).onHand()).isEqualTo(10);
        assertThat(count(ph, "select count(*) from orders_medication.stock_movement where kind = 'dispense'")).isZero();
    }

    @Test
    void aNonFefoChoiceNeedsThePharmacistAndAReasonThatIsRecordedAndAudited() {
        TenantContext ph = ctx("ten_f4", "pharmacist", "*");
        TenantContext adm = ctx("ten_f4", "admin", "*");
        StockLot first = stock.receive(adm, rec("fac_4", "Metro", "M-1", TODAY.plusDays(30), 10), "k1");
        StockLot second = stock.receive(adm, rec("fac_4", "Metro", "M-2", TODAY.plusDays(300), 10), "k2");
        // role first, then body: a clinician cannot choose a lot at all (not even with a reason)
        kind(() -> stock.dispense(ctx("ten_f4", "clinician", "*"), "fac_4", first.id(), 1, "n1", second.id(), "reason"), Kind.FEFO_OVERRIDE_REQUIRED);
        kind(() -> stock.dispense(ph, "fac_4", first.id(), 1, "n2", second.id(), " "), Kind.INVALID);
        kind(() -> stock.dispense(ph, "fac_4", first.id(), 1, "n3", second.id(), null), Kind.INVALID);
        assertThat(count(ph, "select count(*) from orders_medication.stock_movement where kind = 'dispense'")).isZero();
        int before = AUDIT.size();
        var d = stock.dispense(ph, "fac_4", first.id(), 2, "n4", second.id(), "the first lot packaging is damaged");
        assertThat(d.lotId()).isEqualTo(second.id());
        var mv = stock.movements(rd(ph), second.id(), null, 5).items().get(0);
        assertThat(mv.fefoOverrideReason()).isEqualTo("the first lot packaging is damaged");
        assertThat(mv.fefoRecommendedLot()).isEqualTo(first.id());
        assertThat(mv.fefoAuthorisedBy()).isEqualTo("u-pharmacist");
        assertThat(AUDIT.subList(before, AUDIT.size())).anyMatch(a -> a.contains("FEFO override") && a.contains("packaging is damaged"));
        // choosing the FEFO lot itself needs no reason
        assertThat(stock.dispense(ph, "fac_4", first.id(), 1, "n5", first.id(), null).deducted()).isEqualTo(1);
        // a lot of another medication cannot be chosen
        StockLot other = stock.receive(adm, rec("fac_4", "Other drug", "O-1", TODAY.plusDays(30), 10), "k3");
        kind(() -> stock.dispense(ph, "fac_4", first.id(), 1, "n6", other.id(), "x"), Kind.INVALID);
        // the manual decrement route cannot be used to bypass FEFO
        kind(() -> stock.decrement(adm, second.id(), 1, "m2"), Kind.FEFO_OVERRIDE_REQUIRED);
        assertThat(stock.decrement(adm, first.id(), 1, "m3").onHand()).isEqualTo(8);
    }

    @Test
    void theHttpEntryIsPharmacistOnlyIdempotentAndRechecksFacilityOnReplay() {
        TenantContext ph = ctx("ten_f5", "pharmacist", "fac_5");
        TenantContext adm = ctx("ten_f5", "admin", "*");
        StockLot lot = stock.receive(adm, rec("fac_5", "Ibu", "I-1", TODAY.plusDays(100), 10), "k1");
        kind(() -> stock.dispenseOnRequest(ctx("ten_f5", "clinician", "*"), "fac_5", lot.id(), 1, null, null, "d1"), Kind.FORBIDDEN);
        kind(() -> stock.dispenseOnRequest(ph, "fac_5", lot.id(), 1, null, null, null), Kind.INVALID);
        kind(() -> stock.dispenseOnRequest(ctx("ten_f5", "pharmacist", "fac_other"), "fac_5", lot.id(), 1, null, null, "d1"), Kind.FACILITY_FORBIDDEN);
        assertThat(stock.dispenseOnRequest(ph, "fac_5", lot.id(), 3, null, null, "d1").deducted()).isEqualTo(3);
        assertThat(stock.dispenseOnRequest(ph, "fac_5", lot.id(), 3, null, null, "d1").replay()).isTrue();
        kind(() -> stock.dispenseOnRequest(ph, "fac_5", lot.id(), 4, null, null, "d1"), Kind.IDEMPOTENCY_CONFLICT);
        assertThat(stock.get(rd(ph), lot.id()).onHand()).isEqualTo(7);
        kind(() -> stock.dispenseOnRequest(ctx("ten_f5", "pharmacist", "fac_other"), "fac_5", lot.id(), 3, null, null, "d1"), Kind.FACILITY_FORBIDDEN);   // replay re-checks facility access
    }

    // ---- lot status ---------------------------------------------------------------------------------------------------------
    @Test
    void onlyThePharmacistChangesStatusWithAReasonVersionCheckAndAnAuditedEvent() {
        TenantContext ph = ctx("ten_f6", "pharmacist", "*");
        TenantContext adm = ctx("ten_f6", "admin", "*");
        StockLot lot = stock.receive(adm, rec("fac_6", "Zinc", "Z-1", TODAY.plusDays(100), 10), "k1");
        for (String role : List.of("admin", "clinician", "saas_admin", "system")) {
            kind(() -> stock.changeStatus(ctx("ten_f6", role, "*"), lot.id(), null, null, null, null, null), Kind.FORBIDDEN);   // role before body
        }
        kind(() -> stock.changeStatus(ph, lot.id(), Status.QUARANTINED, " ", null, lot.version(), "s1"), Kind.INVALID);
        kind(() -> stock.changeStatus(ph, lot.id(), Status.QUARANTINED, "why", null, lot.version() + 5, "s1"), Kind.VERSION_CONFLICT);
        int before = AUDIT.size();
        var q = stock.changeStatus(ph, lot.id(), Status.QUARANTINED, "cold chain breach suspected", null, lot.version(), "s2");
        assertThat(q.status()).isEqualTo(Status.QUARANTINED);
        assertThat(q.version()).isGreaterThan(lot.version());
        assertThat(AUDIT.subList(before, AUDIT.size())).anyMatch(a -> a.contains("STOCK_LOT_STATUS_CHANGE") && a.contains("cold chain breach suspected"));
        assertThat(stock.changeStatus(ph, lot.id(), Status.QUARANTINED, "cold chain breach suspected", null, lot.version(), "s2").version()).isEqualTo(q.version());   // idempotent replay
        kind(() -> stock.changeStatus(ph, lot.id(), Status.RECALLED, "different", null, lot.version(), "s2"), Kind.IDEMPOTENCY_CONFLICT);
        kind(() -> stock.changeStatus(ph, lot.id(), Status.QUARANTINED, "again", null, q.version(), "s3"), Kind.INVALID);   // no change
        var back = stock.changeStatus(ph, lot.id(), Status.AVAILABLE, "reviewed, cold chain intact", null, q.version(), "s4");
        assertThat(back.isUsableOn(TODAY)).isTrue();
        var recalled = stock.changeStatus(ph, lot.id(), Status.RECALLED, "supplier recall", null, back.version(), "s5");
        kind(() -> stock.changeStatus(ph, lot.id(), Status.AVAILABLE, "undo", null, recalled.version(), "s6"), Kind.INVALID);   // recalled is final
        assertThat(count(ph, "select count(*) from orders_medication.stock_lot_status_event where lot_id = ?", lot.id())).isEqualTo(3);
        kind(() -> stock.receive(adm, rec("fac_6", "Zinc", "Z-1", TODAY.plusDays(100), 1), "k9"), Kind.LOT_BLOCKED);   // no receipt into a recalled lot
        kind(() -> stock.changeStatus(ctx("ten_f6", "pharmacist", "fac_other"), lot.id(), Status.EXPIRED, "x", null, recalled.version(), "s7"), Kind.FACILITY_FORBIDDEN);
    }

    @Test
    void aLotWithNoExpiryDateIsReleasedOnlyWithAnUnexpiredDateGivenAtReview() {
        TenantContext ph = ctx("ten_f7", "pharmacist", "*");
        StockLot lot = stock.receive(ctx("ten_f7", "admin", "*"), rec("fac_7", "Gen", "G-1", null, 10), "k1");
        assertThat(lot.status()).isEqualTo(Status.QUARANTINED);
        kind(() -> stock.changeStatus(ph, lot.id(), Status.AVAILABLE, "reviewed", null, lot.version(), "r1"), Kind.INVALID);
        kind(() -> stock.changeStatus(ph, lot.id(), Status.AVAILABLE, "reviewed", TODAY.minusDays(1), lot.version(), "r2"), Kind.LOT_BLOCKED);
        var released = stock.changeStatus(ph, lot.id(), Status.AVAILABLE, "expiry date read from the carton", TODAY.plusDays(60), lot.version(), "r3");
        assertThat(released.expiryDate()).isEqualTo(TODAY.plusDays(60));
        assertThat(released.status()).isEqualTo(Status.AVAILABLE);
        kind(() -> stock.changeStatus(ph, lot.id(), Status.QUARANTINED, "x", TODAY.plusDays(9), released.version(), "r4"), Kind.INVALID);   // a recorded expiry cannot be rewritten
        // the database refuses an available lot without an expiry date
        assertThatThrownBy(() -> tx.execute(ph, () -> app.update("update orders_medication.stock_lot set expiry_date = null where id = ?", lot.id()))).isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---- never negative, tenant isolation -----------------------------------------------------------------------------------
    @Test
    void stockCanNeverGoNegativeInTheServiceOrTheDatabase() {
        TenantContext adm = ctx("ten_f8", "admin", "*");
        StockLot lot = stock.receive(adm, rec("fac_8", "Neg", "N-1", TODAY.plusDays(100), 5), "k1");
        assertThat(stock.decrement(adm, lot.id(), 99, "m1").onHand()).isZero();   // clamped by the service
        assertThatThrownBy(() -> tx.execute(adm, () -> app.update("update orders_medication.stock_lot set on_hand = -1 where id = ?", lot.id()))).isInstanceOf(DataIntegrityViolationException.class);
        var repo = new JdbcStockRepository(app);
        assertThatThrownBy(() -> tx.execute(adm, () -> repo.applyMovement("ten_f8", lot, com.opeshealth.orders_medication.domain.StockMovement.Kind.DISPENSE, -1, "x", "x", false, "u", java.time.Instant.now())))
                .isInstanceOf(StockLot.StockValidationException.class);
    }

    @Test
    void statusEventsAndOverridesAreTenantIsolatedAndAppendOnly() {
        TenantContext a = ctx("ten_f9", "pharmacist", "*");
        TenantContext b = ctx("ten_f10", "pharmacist", "*");
        StockLot lot = stock.receive(ctx("ten_f9", "admin", "*"), rec("fac_9", "Iso", "I-1", TODAY.plusDays(100), 5), "k1");
        stock.changeStatus(a, lot.id(), Status.QUARANTINED, "isolation test", null, lot.version(), "i1");
        assertThat(count(a, "select count(*) from orders_medication.stock_lot_status_event")).isEqualTo(1);
        assertThat(count(b, "select count(*) from orders_medication.stock_lot_status_event")).isZero();
        kind(() -> stock.changeStatus(b, lot.id(), Status.RECALLED, "cross tenant", null, 1L, "i2"), Kind.NOT_FOUND);
        assertThatThrownBy(() -> tx.execute(b, () -> app.update("insert into orders_medication.stock_lot_status_event (tenant_id, lot_id, from_status, to_status, reason, actor) values ('ten_f9', ?, 'available', 'recalled', 'x', 'u')", lot.id())))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update orders_medication.stock_lot_status_event set reason = 'edited'"))).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from orders_medication.stock_lot_status_event"))).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
}
