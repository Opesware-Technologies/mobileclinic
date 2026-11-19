package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.orders_medication.application.MedicationSafetyService;
import com.opeshealth.orders_medication.application.ProductIdentifierService;
import com.opeshealth.orders_medication.application.RxPorts;
import com.opeshealth.orders_medication.application.RxService;
import com.opeshealth.orders_medication.application.RxService.ConfirmedItem;
import com.opeshealth.orders_medication.application.RxService.CreateInput;
import com.opeshealth.orders_medication.application.RxService.LineInput;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.orders_medication.application.StockService.ReceiveInput;
import com.opeshealth.orders_medication.domain.DispenseSafety;
import com.opeshealth.orders_medication.domain.Rx;
import com.opeshealth.orders_medication.domain.StockLot.Category;
import com.opeshealth.orders_medication.domain.StockLot.Form;
import com.opeshealth.orders_medication.infrastructure.JdbcProductIdentifierRepository;
import com.opeshealth.orders_medication.infrastructure.JdbcRxRepository;
import com.opeshealth.orders_medication.infrastructure.JdbcSafetyDatasetRepository;
import com.opeshealth.orders_medication.infrastructure.JdbcStockRepository;
import com.opeshealth.orders_medication.infrastructure.OutboxStockEvents;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.application.ChargeAdjustmentService;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.infrastructure.JdbcCatalogueRepository;
import com.opeshealth.revenue_cycle.infrastructure.JdbcTariffRepository;
import com.opeshealth.revenue_cycle.infrastructure.OutboxRevenueEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * C-14 on real PostgreSQL as the NOBYPASSRLS app role: the pharmacist's dispense review (banner, allergies, active medications, dataset alerts with severity, FEFO lot, price,
 * barcodes), verification refused until every required alert has an override reason (stored, audited), scan-to-dispense (wrong product refused, skip needs a reason), partial
 * dispensing, the undo window (stock back to the very lots, charge reversed, one transaction, audited) and the billing reversal itself. Synthetic codes and names only.
 */
class RxDispenseSafetyTest {
    static final class MutableClock extends Clock {
        Instant now = Instant.now();
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId z) { return this; }
        @Override public Instant instant() { return now; }
    }

    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, su;
    private static RlsTenantScopedTransactions tx;
    private static StockService stock;
    private static RxService rx;
    private static ProductIdentifierService ids;
    private static MedicationSafetyService safety;
    private static final MutableClock CLOCK = new MutableClock();
    private static final Map<String, String[]> CONSULTS = new HashMap<>();
    private static final Map<String, Integer> BILLED = new HashMap<>();
    private static final List<String> REVERSED = new ArrayList<>();
    private static final List<String> AUDIT = new ArrayList<>();
    private static final Map<String, List<String>> ALLERGIES = new HashMap<>();
    private static boolean failReverse;

    private static final String DS = """
        {"schema":"opes.medication-safety.dataset/1","source":"Synthetic","sourceVersion":"1","licence":"test",
         "interactions":[{"a":{"system":"ATC","code":"Z99AA01"},"b":{"system":"ATC","code":"Z98BB02"},"severity":"major","mechanism":"synthetic"}]}""";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(RxDispenseSafetyTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rxs_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_s' || g, 'S' || g FROM generate_series(1, 9) g");
        }
        su = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rxs_login", "postgres"), "rxs_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var events = new OutboxStockEvents(app);
        var idem = new JdbcIdempotencyKeys(app);
        var audit = (com.opeshealth.platform.application.AuditRecorder) (ctx, fac, action, entity, details) -> AUDIT.add(ctx.tenantId() + "|" + action + "|" + entity + "|" + details);
        stock = new StockService(tx, new JdbcStockRepository(app), events, idem, CLOCK).withAudit(audit);
        RxPorts.Consultations consultations = (ctx, id) -> Optional.ofNullable(CONSULTS.get(id)).map(c -> new RxPorts.Consultations.Consultation(id, c[0], c[1]));
        RxPorts.Billing billing = new RxPorts.Billing() {
            @Override public Posted post(TenantContext ctx, String patient, List<String> refs, String d, int q, String key) { BILLED.merge(key, q, Integer::sum); return new Posted("inv", false, false); }
            @Override public Optional<Long> unitPrice(TenantContext ctx, List<String> refs) { return refs.contains("Unpriced") ? Optional.empty() : Optional.of(250L); }
            @Override public Reversed reverse(TenantContext ctx, String sourceKey, String reversalKey, String reason) {
                if (failReverse) throw new StockException(Kind.CONFLICT, "the invoice is paid; correct it with a credit note");
                REVERSED.add(sourceKey); return new Reversed("inv", 250L * BILLED.get(sourceKey), false);
            }
        };
        safety = new MedicationSafetyService(tx, new JdbcSafetyDatasetRepository(app), CLOCK).withGates((c, g) -> true);
        var idRepo = new JdbcProductIdentifierRepository(app);
        ids = new ProductIdentifierService(tx, idRepo, idem, CLOCK).withAudit(audit);
        RxPorts.Patients patients = (ctx, id) -> Optional.of(new RxPorts.Patients.PatientBanner(id, "Synthetic Patient", 40, "female", "MRN-" + id, ALLERGIES.getOrDefault(id, List.of()), ALLERGIES.containsKey(id), null));
        rx = new RxService(tx, new JdbcRxRepository(app), stock, consultations, billing, events, idem, CLOCK).withAudit(audit)
                .withDispenseSafety(new RxService.DispenseSafetyDeps(safety, idRepo, new JdbcStockRepository(app), patients, new RxService.DispenseSettings(Set.of("*"), 5, Duration.ofMinutes(10), true)));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false); }
    private static int onHand(TenantContext c, String lot) { return tx.execute(c, () -> app.queryForObject("select on_hand from orders_medication.stock_lot where tenant_id = ? and id = ?", Integer.class, c.tenantId(), lot)); }

    private static String lot(TenantContext admin, String fac, String name, String batch, int qty, int expiryMonths) {
        return stock.receive(admin, new ReceiveInput(fac, name, name + " generic", Category.ANTIMALARIAL, Form.TABLET, "tab", qty, 1, batch, LocalDate.now().plusMonths(expiryMonths)), "lot-" + name + batch + admin.tenantId()).id();
    }

    private static String consult(String fac, String patient) { String id = "enc-" + CONSULTS.size(); CONSULTS.put(id, new String[] {fac, patient}); return id; }

    private static Rx.Order order(String tenant, String enc, String key, String lotId, int qty) {
        return rx.create(ctx(tenant, "clinician"), new CreateInput(enc, List.of(new LineInput(lotId, "Synthetic " + lotId, "1 tab", "BD", 5, qty, "")), "LIC", "SIG"), key);
    }

    private static void register(String tenant, String fac, String item, String kind, String value) {
        ids.register(ctx(tenant, "pharmacist"), new ProductIdentifierService.Input(fac, item, kind, value), "id-" + tenant + item + kind + value);
    }

    @Test
    void reviewShowsBannerActiveMedsAlertsFefoAndPriceAndVerificationNeedsOverrideReasons() {
        String t = "ten_s1";
        TenantContext admin = ctx(t, "admin"), ph = ctx(t, "pharmacist");
        safety.importDataset(admin, new tools.jackson.databind.json.JsonMapper().readTree(DS), "ds-1");
        String older = lot(admin, "fac1", "Alpha", "A-1", 30, 2);
        lot(admin, "fac1", "Alpha", "A-0", 30, 1);                    // earlier expiry: the FEFO suggestion
        String beta = lot(admin, "fac1", "Beta", "B-1", 30, 6);
        register(t, "fac1", "Alpha", "atc", "Z99AA01");
        register(t, "fac1", "Beta", "atc", "Z98BB02");
        register(t, "fac1", "Alpha", "barcode", "5000000000017");
        String enc = consult("fac1", "pat-1");
        ALLERGIES.put("pat-1", List.of("penicillin"));
        Rx.Order current = order(t, enc, "o-cur", beta, 10);
        rx.verify(ph, current.id(), current.version(), List.of());     // Beta alone has no interaction and no allergy match: verifies without overrides
        Rx.Order o = order(t, enc, "o-new", older, 20);
        var r = rx.review(ph, o.id());
        assertThat(r.patient().allergies()).containsExactly("penicillin");
        assertThat(r.patient().ageYears()).isEqualTo(40);
        assertThat(r.activeMedications()).extracting(RxService.ActiveMedication::orderId).contains(current.id());
        assertThat(r.safety().status()).isEqualTo("checked");
        var alert = r.safety().alerts().stream().filter(a -> a.type().equals("interaction")).findFirst().orElseThrow();
        assertThat(alert.severity()).isEqualTo("major");
        assertThat(alert.overrideRequired()).isTrue();
        var line = r.lines().get(0);
        assertThat(line.suggestedLot().batchNumber()).isEqualTo("A-0");
        assertThat(line.unitPriceXaf()).isEqualTo(250L);
        assertThat(line.barcodes()).containsExactly("5000000000017");
        // role before anything; no reason / short reason / unknown alert -> refused, nothing changes
        assertThatThrownBy(() -> rx.verify(ctx(t, "clinician"), o.id(), o.version(), List.of())).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> rx.verify(ph, o.id(), o.version(), List.of())).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.OVERRIDE_REQUIRED));
        assertThatThrownBy(() -> rx.verify(ph, o.id(), o.version(), List.of(new DispenseSafety.Override(alert.key(), "ok")))).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.OVERRIDE_REQUIRED));
        assertThatThrownBy(() -> rx.verify(ph, o.id(), o.version(), List.of(new DispenseSafety.Override(alert.key(), "monitored closely"), new DispenseSafety.Override("a-bogus", "whatever reason"))))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        Rx.Order v = rx.verify(ph, o.id(), o.version(), List.of(new DispenseSafety.Override(alert.key(), "monitored closely")));
        assertThat(v.state()).isEqualTo(Rx.State.PHARMACIST_VERIFIED);
        var after = rx.review(ph, o.id());
        assertThat(after.overrides()).singleElement().satisfies(x -> { assertThat(x.reason()).isEqualTo("monitored closely"); assertThat(x.severity()).isEqualTo("major"); });
        assertThat(AUDIT).anyMatch(a -> a.contains("overridden at verification") && a.contains("monitored closely"));
    }

    @Test
    void recordedAllergyMatchingTheProductNameIsAnAlertAndNoDatasetIsReportedAsNotChecked() {
        String t = "ten_s2";
        TenantContext admin = ctx(t, "admin"), ph = ctx(t, "pharmacist");
        String l = lot(admin, "fac2", "Gamma", "G-1", 10, 3);
        String enc = consult("fac2", "pat-2");
        ALLERGIES.put("pat-2", List.of("gamma"));
        Rx.Order o = order(t, enc, "o-g", l, 5);
        var r = rx.review(ph, o.id());
        assertThat(r.safety().status()).isEqualTo("not_configured");
        assertThat(r.safety().notChecked()).anyMatch(n -> n.contains("NOT checked"));
        assertThat(r.safety().alerts()).singleElement().satisfies(a -> { assertThat(a.type()).isEqualTo("allergy_name"); assertThat(a.severity()).isEqualTo("contraindicated"); });
        assertThatThrownBy(() -> rx.verify(ph, o.id(), o.version())).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.OVERRIDE_REQUIRED));
    }

    @Test
    void scanToDispenseRefusesTheWrongProductAndRequiresASkipReasonPartialDispenseWorks() {
        String t = "ten_s3";
        TenantContext admin = ctx(t, "admin"), ph = ctx(t, "pharmacist");
        String delta = lot(admin, "fac3", "Delta", "D-1", 50, 3);
        lot(admin, "fac3", "Epsilon", "E-1", 50, 3);
        register(t, "fac3", "Delta", "barcode", "5000000000024");
        register(t, "fac3", "Epsilon", "barcode", "5000000000031");
        Rx.Order o = order(t, consult("fac3", "pat-3"), "o-d", delta, 20);
        Rx.Order v = rx.verify(ph, o.id(), o.version());
        assertThatThrownBy(() -> rx.dispenseConfirmed(ph, o.id(), v.version(), List.of(new ConfirmedItem(0, 5, "5000000000031", null, null, null)), "k-wrong"))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.WRONG_PRODUCT));
        assertThatThrownBy(() -> rx.dispenseConfirmed(ph, o.id(), v.version(), List.of(new ConfirmedItem(0, 5, "0000000000000", null, null, null)), "k-unknown"))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.WRONG_PRODUCT));
        assertThatThrownBy(() -> rx.dispenseConfirmed(ph, o.id(), v.version(), List.of(new ConfirmedItem(0, 5, null, "no", null, null)), "k-noreason"))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThat(onHand(admin, delta)).isEqualTo(50);                       // nothing moved on a refusal
        var out = rx.dispenseConfirmed(ph, o.id(), v.version(), List.of(new ConfirmedItem(0, 5, "]E05000000000024", null, null, null)), "k-ok");
        assertThat(out.order().state()).isEqualTo(Rx.State.PARTIALLY_DISPENSED);
        assertThat(onHand(admin, delta)).isEqualTo(45);
        String scanned = tx.execute(admin, () -> app.queryForObject("select scan_barcode from orders_medication.rx_dispensing where tenant_id = ? and order_id = ? and kind = 'dispense'", String.class, t, o.id()));
        assertThat(scanned).isEqualTo("5000000000024");
        var out2 = rx.dispenseConfirmed(ph, o.id(), out.order().version(), List.of(new ConfirmedItem(0, 15, null, "label damaged", null, null)), "k-skip");
        assertThat(out2.order().state()).isEqualTo(Rx.State.DISPENSED);
        assertThat(rx.remainingForConsultation(ph, o.encounterId(), delta)).contains(0);
    }

    @Test
    void undoWithinTheWindowReturnsStockToTheSameLotsAndReversesTheChargeAtomically() {
        String t = "ten_s4";
        TenantContext admin = ctx(t, "admin"), ph = ctx(t, "pharmacist");
        String first = lot(admin, "fac4", "Zeta", "Z-0", 3, 1);               // FEFO spills: 3 from Z-0, the rest from Z-1
        String second = lot(admin, "fac4", "Zeta", "Z-1", 20, 4);
        Rx.Order o = order(t, consult("fac4", "pat-4"), "o-z", first, 8);
        Rx.Order v = rx.verify(ph, o.id(), o.version());
        var out = rx.dispenseConfirmed(ph, o.id(), v.version(), List.of(new ConfirmedItem(0, 8, null, "no barcode on box", null, null)), "k-z");
        assertThat(onHand(admin, first)).isZero();
        assertThat(onHand(admin, second)).isEqualTo(15);
        Rx.Dispensing d = out.dispensings().get(0);
        assertThat(rx.review(ph, o.id()).voidable()).extracting(Rx.Dispensing::id).containsExactly(d.id());
        // a refused billing reversal rolls the whole undo back
        failReverse = true;
        assertThatThrownBy(() -> rx.voidDispensing(ph, o.id(), d.id(), out.order().version(), "wrong patient picked", "v-fail")).isInstanceOf(StockException.class);
        failReverse = false;
        assertThat(onHand(admin, first)).isZero();
        assertThatThrownBy(() -> rx.voidDispensing(ph, o.id(), d.id(), out.order().version(), "x", "v-short")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        var undone = rx.voidDispensing(ph, o.id(), d.id(), out.order().version(), "wrong patient picked", "v-1");
        assertThat(onHand(admin, first)).isEqualTo(3);
        assertThat(onHand(admin, second)).isEqualTo(20);
        assertThat(REVERSED).contains(d.billingRef());
        assertThat(undone.order().state()).isEqualTo(Rx.State.PHARMACIST_VERIFIED);
        assertThat(undone.order().lines().get(0).quantityDispensed()).isZero();
        assertThat(AUDIT).anyMatch(a -> a.contains("Undo of dispensing " + d.id()) && a.contains("wrong patient picked"));
        assertThat(rx.voidDispensing(ph, o.id(), d.id(), out.order().version(), "wrong patient picked", "v-1").replay()).isTrue();    // idempotent
        assertThatThrownBy(() -> rx.voidDispensing(ph, o.id(), d.id(), undone.order().version(), "again please", "v-2")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.CONFLICT));
        // outside the window: refused, a return is the way back
        var again = rx.dispenseConfirmed(ph, o.id(), undone.order().version(), List.of(new ConfirmedItem(0, 2, null, "no barcode on box", null, null)), "k-z2");
        CLOCK.now = CLOCK.now.plus(Duration.ofMinutes(11));
        try {
            assertThatThrownBy(() -> rx.voidDispensing(ph, o.id(), again.dispensings().get(0).id(), again.order().version(), "too late now", "v-late"))
                    .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.CONFLICT));
        } finally { CLOCK.now = Instant.now(); }
        assertThatThrownBy(() -> rx.voidDispensing(ctx(t, "clinician"), o.id(), d.id(), 1, "x", "v-role")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
    }

    @Test
    void chargeReversalAdjustsAnOpenInvoiceOnceAndRefusesAPaidOne() {
        String t = "ten_s5";
        var adj = new ChargeAdjustmentService(tx, app, new JdbcTariffRepository(app), new JdbcCatalogueRepository(app), new OutboxRevenueEvents(app), CLOCK);
        for (String[] inv : List.of(new String[] {"inv-open", "unpaid", "1000"}, new String[] {"inv-paid", "paid", "0"})) {
            su.update("insert into revenue_cycle.invoice (tenant_id, id, facility_id, invoice_number, patient_id, patient_name, issued_at, due_date, status, subtotal, tax, discount, total_amount, balance_due, created_by_actor)"
                    + " values (?,?,?,?,?,?,now(),current_date,?,1000,0,0,1000,?,'x')", t, inv[0], "fac5", "N-" + inv[0], "p5", "Synthetic", inv[1], Long.parseLong(inv[2]));
            su.update("insert into revenue_cycle.invoice_line (tenant_id, invoice_id, position, facility_id, description, quantity, unit_price, total, category) values (?,?,0,'fac5','Dispensed',4,250,1000,'pharmacy')", t, inv[0]);
            su.update("insert into revenue_cycle.charge_posting (tenant_id, source_key, facility_id, patient_id, invoice_id, line_position, kind, unpriced, posted_at) values (?,?,?,?,?,0,'medication',false,now())",
                    t, "src-" + inv[0], "fac5", "p5", inv[0]);
        }
        TenantContext ph = ctx(t, "pharmacist");
        assertThatThrownBy(() -> adj.reverse(ctx(t, "cashier"), "src-inv-open", "r1", "undo")).isInstanceOfSatisfying(RevenueException.class, e -> assertThat(e.kind()).isEqualTo(RevenueException.Kind.FORBIDDEN));
        var r = adj.reverse(ph, "src-inv-open", "r1", "undo of dispensing");
        assertThat(r.amount()).isEqualTo(1000);
        var row = su.queryForMap("select discount, total_amount, balance_due from revenue_cycle.invoice where tenant_id = ? and id = 'inv-open'", t);
        assertThat(row).containsEntry("discount", 1000L).containsEntry("total_amount", 0L).containsEntry("balance_due", 0L);
        assertThat(adj.reverse(ph, "src-inv-open", "r1", "undo of dispensing").replay()).isTrue();
        assertThatThrownBy(() -> adj.reverse(ph, "src-inv-open", "r2", "undo again")).isInstanceOfSatisfying(RevenueException.class, e -> assertThat(e.kind()).isEqualTo(RevenueException.Kind.VERSION_CONFLICT));
        assertThatThrownBy(() -> adj.reverse(ph, "src-inv-paid", "r3", "undo")).isInstanceOfSatisfying(RevenueException.class, e -> assertThat(e.kind()).isEqualTo(RevenueException.Kind.VERSION_CONFLICT));
        assertThatThrownBy(() -> adj.reverse(ctx("ten_s6", "pharmacist"), "src-inv-open", "r9", "undo elsewhere"))     // RLS: another tenant sees no charge
                .isInstanceOfSatisfying(RevenueException.class, e -> assertThat(e.kind()).isEqualTo(RevenueException.Kind.NOT_FOUND));
    }
}
