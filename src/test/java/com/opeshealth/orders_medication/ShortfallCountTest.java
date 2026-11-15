package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.orders_medication.application.StockService.CountLineInput;
import com.opeshealth.orders_medication.application.StockService.ReceiveInput;
import com.opeshealth.orders_medication.application.StockService.ResolutionInput;
import com.opeshealth.orders_medication.domain.Shortfall;
import com.opeshealth.orders_medication.domain.Shortfall.ResolutionType;
import com.opeshealth.orders_medication.domain.StockCount;
import com.opeshealth.orders_medication.domain.StockCount.SignerRole;
import com.opeshealth.orders_medication.domain.StockLot;
import com.opeshealth.orders_medication.domain.StockLot.Category;
import com.opeshealth.orders_medication.domain.StockLot.Form;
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
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * W2 / PR2 on real PostgreSQL as the NOBYPASSRLS application role: typed shortfall resolution (pharmacist only, stock created or a named reference, never a bare note), per item per site
 * thresholds (UNSET until set), the signed lot-level opening count (two different signers) and tenant isolation of the new tables.
 */
class ShortfallCountTest {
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
        java.io.File root = new java.io.File(ShortfallCountTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sc_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_c' || g, 'C' || g FROM generate_series(1, 12) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sc_login", "postgres"), "sc_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        stock = new StockService(tx, new JdbcStockRepository(app), new OutboxStockEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC())
                .withAudit((ctx, fac, action, id, details) -> AUDIT.add(ctx.tenantId() + "|" + action + "|" + id + "|" + details));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String actor, String... fac) { return new TenantContext(tenant, Set.of(fac), actor, Set.of(role), false); }
    private static TenantContext ph(String t) { return ctx(t, "pharmacist", "u-ph-" + t, "*"); }
    private static TenantContext adm(String t) { return ctx(t, "admin", "u-admin-" + t, "*"); }

    private static ReceiveInput rec(String fac, String name, String batch, LocalDate expiry, int qty, Integer min) {
        return new ReceiveInput(fac, name, "g", Category.ANTIMALARIAL, Form.TABLET, "strips", qty, min, batch, expiry);
    }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    private static void kind(Runnable r, Kind k) { assertThatThrownBy(r::run).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(k)); }

    private static Shortfall shortfall(TenantContext p, StockLot lot, int requested, String source) {
        stock.dispense(p, lot.facilityId(), lot.id(), requested, source);
        return stock.shortfalls(adm(p.tenantId()), Shortfall.Status.OPEN, null, 50).items().stream().filter(s -> s.reference().equals(source)).findFirst().orElseThrow();
    }

    // ---- shortfalls -----------------------------------------------------------------------------------------------------------
    @Test
    void onlyThePharmacistResolvesAShortfallAndANoteAloneIsRefused() {
        String t = "ten_c1";
        StockLot lot = stock.receive(adm(t), rec("fac_1", "Item A", "A-1", TODAY.plusDays(100), 5, 2), "k1");
        Shortfall s = shortfall(ph(t), lot, 9, "rx:1");
        assertThat(s.missing()).isEqualTo(4);
        ResolutionInput ok = new ResolutionInput(ResolutionType.VERIFIED_RECEIPT, "delivery checked against the invoice", "GRN-77", 4, lot.id(), null);
        for (String role : List.of("admin", "clinician", "saas_admin", "system", "triage_nurse")) {
            kind(() -> stock.resolveShortfallTyped(ctx(t, role, "u-" + role, "*"), s.id(), null, null), Kind.FORBIDDEN);   // role before body
        }
        kind(() -> stock.resolveShortfall(adm(t), s.id(), "recount, nothing missing"), Kind.RESOLUTION_REFUSED);       // a note that creates no stock
        kind(() -> stock.resolveShortfall(ctx(t, "patient", "u-p", "*"), s.id(), "x"), Kind.FORBIDDEN);
        kind(() -> stock.resolveShortfallTyped(ph(t), s.id(), null, "r1"), Kind.INVALID);
        kind(() -> stock.resolveShortfallTyped(ph(t), s.id(), new ResolutionInput(ResolutionType.VERIFIED_RECEIPT, " ", "GRN", 4, lot.id(), null), "r1"), Kind.INVALID);
        kind(() -> stock.resolveShortfallTyped(ph(t), s.id(), new ResolutionInput(ResolutionType.VERIFIED_RECEIPT, "why", "GRN", 0, lot.id(), null), "r1"), Kind.INVALID);
        kind(() -> stock.resolveShortfallTyped(ph(t), s.id(), new ResolutionInput(ResolutionType.VERIFIED_RECEIPT, "why", "GRN", 4, null, null), "r1"), Kind.INVALID);
        kind(() -> stock.resolveShortfallTyped(ph(t), s.id(), new ResolutionInput(ResolutionType.UNFULFILLED_CANCELLED, "why", null, null, null, null), "r1"), Kind.INVALID);
        kind(() -> stock.resolveShortfallTyped(ph(t), s.id(), ok, null), Kind.INVALID);
        assertThat(count(adm(t), "select count(*) from orders_medication.stock_shortfall where status = 'resolved'")).isZero();
        int before = AUDIT.size();
        Shortfall done = stock.resolveShortfallTyped(ph(t), s.id(), ok, "r2");
        assertThat(done.status()).isEqualTo(Shortfall.Status.RESOLVED);
        assertThat(done.resolutionType()).isEqualTo(ResolutionType.VERIFIED_RECEIPT);
        assertThat(done.resolvedBy()).isEqualTo("u-ph-" + t);
        assertThat(stock.get(adm(t), lot.id()).onHand()).isEqualTo(4);   // the receipt created stock on the ledger
        assertThat(AUDIT.subList(before, AUDIT.size())).anyMatch(a -> a.contains("STOCK_SHORTFALL_RESOLVED") && a.contains("GRN-77"));
        assertThat(stock.resolveShortfallTyped(ph(t), s.id(), ok, "r2").id()).isEqualTo(s.id());                          // idempotent replay
        kind(() -> stock.resolveShortfallTyped(ph(t), s.id(), new ResolutionInput(ResolutionType.VERIFIED_RECEIPT, "other", "GRN-1", 1, lot.id(), null), "r2"), Kind.IDEMPOTENCY_CONFLICT);
        kind(() -> stock.resolveShortfallTyped(ph(t), s.id(), ok, "r3"), Kind.VERSION_CONFLICT);                            // already resolved
        kind(() -> stock.resolveShortfallTyped(ctx(t, "pharmacist", "u-other", "fac_other"), s.id(), ok, "r2"), Kind.FACILITY_FORBIDDEN);   // replay re-checks facility
    }

    @Test
    void substitutionAndCancellationNeedAReferenceAndCreateNoStockAndTransferMovesStockNeverBelowZero() {
        String t = "ten_c2";
        StockLot here = stock.receive(adm(t), rec("fac_a", "Item B", "B-1", TODAY.plusDays(100), 2, 1), "k1");
        StockLot there = stock.receive(adm(t), rec("fac_b", "Item B", "B-9", TODAY.plusDays(100), 10, 1), "k2");
        Shortfall s1 = shortfall(ph(t), here, 6, "rx:s1");
        Shortfall s2 = shortfall(ph(t), here, 3, "rx:s2");
        Shortfall s3 = shortfall(ph(t), here, 5, "rx:s3");
        var sub = stock.resolveShortfallTyped(ph(t), s1.id(), new ResolutionInput(ResolutionType.APPROVED_SUBSTITUTION_WITH_REVISED_ORDER, "prescriber approved another brand", "RX-REV-5", null, null, null), "a1");
        assertThat(sub.resolutionType()).isEqualTo(ResolutionType.APPROVED_SUBSTITUTION_WITH_REVISED_ORDER);
        var canc = stock.resolveShortfallTyped(ph(t), s2.id(), new ResolutionInput(ResolutionType.UNFULFILLED_CANCELLED, "patient left", "CANC-1", null, null, null), "a2");
        assertThat(canc.status()).isEqualTo(Shortfall.Status.RESOLVED);
        assertThat(stock.get(adm(t), here.id()).onHand()).isZero();   // neither created stock
        kind(() -> stock.resolveShortfallTyped(ph(t), s3.id(), new ResolutionInput(ResolutionType.TRANSFER, "from sister site", "TR-1", 99, here.id(), there.id()), "a3"), Kind.INVALID);   // would take the source below zero
        kind(() -> stock.resolveShortfallTyped(ph(t), s3.id(), new ResolutionInput(ResolutionType.TRANSFER, "from sister site", "TR-1", 3, here.id(), null), "a3"), Kind.INVALID);       // no source lot
        kind(() -> stock.resolveShortfallTyped(ph(t), s3.id(), new ResolutionInput(ResolutionType.TRANSFER, "same site", "TR-1", 3, here.id(), here.id()), "a3"), Kind.INVALID);
        assertThat(stock.get(adm(t), there.id()).onHand()).isEqualTo(10);
        var tr = stock.resolveShortfallTyped(ph(t), s3.id(), new ResolutionInput(ResolutionType.TRANSFER, "from sister site", "TR-1", 3, here.id(), there.id()), "a4");
        assertThat(tr.resolutionQuantity()).isEqualTo(3);
        assertThat(stock.get(adm(t), there.id()).onHand()).isEqualTo(7);
        assertThat(stock.get(adm(t), here.id()).onHand()).isEqualTo(3);
        assertThat(count(adm(t), "select count(*) from orders_medication.stock_movement where reference = ?", "transfer:" + s3.id())).isEqualTo(2);
        assertThat(count(adm(t), "select count(*) from orders_medication.stock_lot where on_hand < 0")).isZero();
    }

    // ---- thresholds -----------------------------------------------------------------------------------------------------------
    @Test
    void aThresholdIsPerItemPerSiteUnsetUntilSetAndLowStockStaysAtOrBelowIt() {
        String t = "ten_c3";
        StockLot noMin = stock.receive(adm(t), rec("fac_1", "Item C", "C-1", TODAY.plusDays(100), 5, null), "k1");
        assertThat(noMin.minThreshold()).isNull();
        assertThat(noMin.thresholdSet()).isFalse();
        assertThat(noMin.isLow()).isFalse();   // UNSET is never reported low
        assertThat(stock.summary(adm(t)).lowStockLots()).isZero();
        kind(() -> stock.setThreshold(adm(t), "fac_1", "Item C", 5), Kind.FORBIDDEN);
        kind(() -> stock.setThreshold(ph(t), "fac_1", "Item C", -1), Kind.INVALID);
        kind(() -> stock.setThreshold(ph(t), "fac_1", "No such item", 5), Kind.NOT_FOUND);
        stock.setThreshold(ph(t), "fac_1", "item c", 5);   // case-insensitive item
        var lot = stock.get(adm(t), noMin.id());
        assertThat(lot.minThreshold()).isEqualTo(5);
        assertThat(lot.isLow()).isTrue();                   // on_hand 5 <= 5
        assertThat(stock.summary(adm(t)).lowStockLots()).isEqualTo(1);
        assertThat(stock.list(adm(t), "", null, false, true, null, 10).items()).hasSize(1);
        // a second lot of the item at the same site shares the threshold; another site has none
        StockLot second = stock.receive(adm(t), rec("fac_1", "Item C", "C-2", TODAY.plusDays(200), 50, 99), "k2");   // 99 does NOT overwrite the pharmacist's value
        assertThat(second.minThreshold()).isEqualTo(5);
        assertThat(second.isLow()).isFalse();
        StockLot other = stock.receive(adm(t), rec("fac_2", "Item C", "C-3", TODAY.plusDays(200), 1, null), "k3");
        assertThat(other.thresholdSet()).isFalse();
        // a receipt that supplies a threshold where none exists sets it
        StockLot first = stock.receive(adm(t), rec("fac_2", "Item D", "D-1", TODAY.plusDays(200), 4, 4), "k4");
        assertThat(first.minThreshold()).isEqualTo(4);
        assertThat(count(adm(t), "select count(*) from orders_medication.stock_item_threshold")).isEqualTo(2);
        assertThat(count(adm("ten_c4"), "select count(*) from orders_medication.stock_item_threshold")).isZero();   // RLS
    }

    // ---- the signed opening count -----------------------------------------------------------------------------------------------
    private static List<CountLineInput> lines() {
        return List.of(new CountLineInput("Item E", "g", Category.ANALGESIC, Form.TABLET, "boxes", "E-1", TODAY.plusDays(90), "Shelf 1", 12),
                new CountLineInput("Item F", "g", Category.ANALGESIC, Form.SYRUP, "bottles", "F-1", null, "Shelf 2", 7));
    }

    @Test
    void openingStockComesOnlyFromACountSignedByTwoDifferentPeople() {
        String t = "ten_c5";
        var p1 = ph(t);
        var lead = adm(t);
        kind(() -> stock.createCount(lead, "fac_1", TODAY, lines(), "c0"), Kind.FORBIDDEN);
        kind(() -> stock.createCount(p1, "fac_1", TODAY, List.of(), "c0"), Kind.INVALID);
        kind(() -> stock.createCount(p1, "fac_1", TODAY.plusDays(2), lines(), "c0"), Kind.INVALID);
        kind(() -> stock.createCount(p1, "fac_1", TODAY, List.of(new CountLineInput("X", "g", Category.SUPPLIES, Form.KIT, "u", "B", null, " ", 1)), "c0"), Kind.INVALID);   // shelf missing
        StockCount c = stock.createCount(p1, "fac_1", TODAY, lines(), "c1");
        assertThat(c.status()).isEqualTo(StockCount.Status.DRAFT);
        assertThat(c.lines()).hasSize(2).allSatisfy(l -> assertThat(l.variance()).isEqualTo(l.countedQuantity() - l.expectedQuantity()));
        assertThat(stock.createCount(p1, "fac_1", TODAY, lines(), "c1").id()).isEqualTo(c.id());   // idempotent
        kind(() -> stock.applyCount(p1, c.id()), Kind.COUNT_REQUIRED);                              // nothing signed
        kind(() -> stock.signCount(ctx(t, "clinician", "u-c", "*"), c.id(), SignerRole.PHARMACIST), Kind.FORBIDDEN);
        kind(() -> stock.signCount(lead, c.id(), SignerRole.PHARMACIST), Kind.FORBIDDEN);          // admin cannot sign as pharmacist
        kind(() -> stock.signCount(p1, c.id(), SignerRole.CLINIC_LEAD), Kind.FORBIDDEN);           // pharmacist cannot sign as clinic lead
        stock.signCount(p1, c.id(), SignerRole.PHARMACIST);
        assertThat(stock.signCount(p1, c.id(), SignerRole.PHARMACIST).signatures()).hasSize(1);    // replay
        kind(() -> stock.applyCount(p1, c.id()), Kind.COUNT_REQUIRED);                              // one signature is not enough
        // the same person cannot be both signers (a user holding both roles)
        var both = new TenantContext(t, Set.of("*"), "u-ph-" + t, Set.of("pharmacist", "admin"), false);
        kind(() -> stock.signCount(both, c.id(), SignerRole.CLINIC_LEAD), Kind.INVALID);
        assertThat(stock.getCount(lead, c.id()).approved()).isFalse();
        StockCount signed = stock.signCount(lead, c.id(), SignerRole.CLINIC_LEAD);
        assertThat(signed.approved()).isTrue();
        assertThat(signed.status()).isEqualTo(StockCount.Status.SIGNED);
        assertThat(signed.signatures()).extracting(StockCount.Signature::signer).containsExactlyInAnyOrder("u-ph-" + t, "u-admin-" + t);
        assertThat(count(lead, "select count(*) from orders_medication.stock_lot")).isZero();     // signing writes no stock
        kind(() -> stock.applyCount(lead, c.id()), Kind.FORBIDDEN);
        StockCount applied = stock.applyCount(p1, c.id());
        assertThat(applied.status()).isEqualTo(StockCount.Status.APPLIED);
        assertThat(count(lead, "select on_hand from orders_medication.stock_lot where batch_number = 'E-1'")).isEqualTo(12);
        assertThat(count(lead, "select count(*) from orders_medication.stock_lot where batch_number = 'F-1' and status = 'quarantined' and expiry_date is null")).isEqualTo(1);   // no expiry: quarantined
        assertThat(count(lead, "select count(*) from orders_medication.stock_movement where reference = ? and kind = 'receipt'", "count:" + c.id())).isEqualTo(2);
        assertThat(count(lead, "select count(*) from orders_medication.stock_lot where min_threshold is not null")).isZero();   // nothing seeded
        assertThat(stock.applyCount(p1, c.id()).status()).isEqualTo(StockCount.Status.APPLIED);                          // once only: no second receipt
        assertThat(count(lead, "select count(*) from orders_medication.stock_movement where reference = ?", "count:" + c.id())).isEqualTo(2);
        kind(() -> stock.createCount(p1, "fac_1", TODAY, lines(), "c2"), Kind.INVALID);                                  // the lots exist now
    }

    @Test
    void countsAreTenantAndFacilityIsolatedAndSignaturesAppendOnly() {
        String t = "ten_c6";
        StockCount c = stock.createCount(ph(t), "fac_1", TODAY, lines(), "c1");
        kind(() -> stock.getCount(adm("ten_c7"), c.id()), Kind.NOT_FOUND);
        kind(() -> stock.getCount(ctx(t, "admin", "u-x", "fac_other"), c.id()), Kind.FACILITY_FORBIDDEN);
        assertThat(stock.counts(adm("ten_c7"), null, 10).items()).isEmpty();
        assertThat(stock.counts(adm(t), null, 10).items()).hasSize(1);
        assertThat(stock.counts(ctx(t, "admin", "u-x", "fac_other"), null, 10).items()).isEmpty();
        stock.signCount(ph(t), c.id(), SignerRole.PHARMACIST);
        assertThatThrownBy(() -> tx.execute(adm(t), () -> app.update("update orders_medication.stock_count_signature set signer = 'x'"))).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> tx.execute(adm(t), () -> app.update("delete from orders_medication.stock_count_line"))).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> tx.execute(adm("ten_c7"), () -> app.update("insert into orders_medication.stock_count_signature (tenant_id, count_id, signer_role, signer) values ('ten_c6', ?, 'clinic_lead', 'evil')", c.id()))).isInstanceOf(DataAccessException.class);
        // the database itself refuses one person signing twice
        assertThatThrownBy(() -> tx.execute(adm(t), () -> app.update("insert into orders_medication.stock_count_signature (tenant_id, count_id, signer_role, signer) values ('ten_c6', ?, 'clinic_lead', ?)", c.id(), "u-ph-" + t))).isInstanceOf(DataAccessException.class);
    }
}
