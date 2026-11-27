package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.orders_medication.application.RxPorts;
import com.opeshealth.orders_medication.application.RxService;
import com.opeshealth.orders_medication.application.RxService.CreateInput;
import com.opeshealth.orders_medication.application.RxService.DispenseItem;
import com.opeshealth.orders_medication.application.RxService.LineInput;
import com.opeshealth.orders_medication.application.RxService.ReturnItem;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.orders_medication.application.StockService.ReceiveInput;
import com.opeshealth.orders_medication.domain.Rx;
import com.opeshealth.orders_medication.domain.StockLot.Category;
import com.opeshealth.orders_medication.domain.StockLot.Form;
import com.opeshealth.orders_medication.infrastructure.JdbcRxRepository;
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
 * W1 prescription lifecycle on real PostgreSQL as the app role (forced RLS): ordered -> pharmacist_verified -> partially_dispensed -> dispensed, roles, consultation link, partial and second
 * dispensing with exact stock and invoice quantities, shortfall, rejection and amendment, cancellation, audited return, idempotency with facility re-check on replay, optimistic concurrency, tenant isolation,
 * append-only records, the double-billing guard and the pharmacy worklist hand-off.
 */
class RxLifecycleTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static StockService stock;
    private static RxService rx;
    private static final Clock CLOCK = Clock.systemUTC();
    private static final Map<String, String[]> CONSULTS = new HashMap<>();        // encounterId -> {facility, patient}
    private static final Map<String, int[]> BILLED = new HashMap<>();             // source key -> {quantity, calls}
    private static final List<String> AUDIT = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(RxLifecycleTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rx_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_r' || g, 'R' || g FROM generate_series(1, 13) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rx_login", "postgres"), "rx_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var events = new OutboxStockEvents(app);
        var idem = new JdbcIdempotencyKeys(app);
        var audit = (com.opeshealth.platform.application.AuditRecorder) (ctx, fac, action, entity, details) -> AUDIT.add(ctx.tenantId() + "|" + ctx.actorId() + "|" + action + "|" + entity + "|" + details);
        stock = new StockService(tx, new JdbcStockRepository(app), events, idem, CLOCK).withAudit(audit);
        RxPorts.Consultations consultations = (ctx, id) -> {
            String[] c = CONSULTS.get(id);
            if (c == null) return Optional.empty();
            if (!ctx.canAccessFacility(c[0])) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return Optional.of(new RxPorts.Consultations.Consultation(id, c[0], c[1]));
        };
        RxPorts.Billing billing = (ctx, patient, refs, description, quantity, key) -> {
            int[] b = BILLED.computeIfAbsent(key, k -> new int[] {quantity, 0});
            b[1]++;
            return new RxPorts.Billing.Posted("inv-1", false, b[1] > 1);          // like ChargePostingService: a repeated source key adds nothing
        };
        rx = new RxService(tx, new JdbcRxRepository(app), stock, consultations, billing, events, idem, CLOCK).withAudit(audit);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }
    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }
    private static int onHand(TenantContext c, String lotId) { return count(c, "select on_hand from orders_medication.stock_lot where tenant_id = ? and id = ?", c.tenantId(), lotId); }

    private static String lot(TenantContext admin, String facility, String name, int qty) {
        return stock.receive(admin, new ReceiveInput(facility, name, "g", Category.ANTIMALARIAL, Form.TABLET, "strips", qty, 1, "B-" + name, LocalDate.now().plusYears(1)), "lot-" + name + facility + admin.tenantId()).id();
    }

    private static String consult(String tenant, String facility) {
        String id = "enc-" + tenant + "-" + CONSULTS.size();
        CONSULTS.put(id, new String[] {facility, "pat-" + id});
        return id;
    }

    private static LineInput line(String lotId, int qty) { return new LineInput(lotId, "Med " + lotId, "1 tab", "BD", 3, qty, "with food"); }

    private static Rx.Order order(TenantContext doc, String enc, String key, LineInput... lines) {
        return rx.create(doc, new CreateInput(enc, List.of(lines), "LIC-001", "SIG-REF-1"), key);
    }

    private static Rx.Order verified(TenantContext doc, TenantContext ph, String enc, String key, LineInput... lines) {
        Rx.Order o = order(doc, enc, key, lines);
        return rx.verify(ph, o.id(), o.version());
    }

    // ---- ordering ---------------------------------------------------------------------------------------------------------------
    @Test
    void onlyALicensedPrescriberOrdersAndTheOrderStaysLinkedToTheConsultation() {
        TenantContext doc = ctx("ten_r1", "clinician", "*");
        String enc = consult("ten_r1", "fac_r1");
        // role BEFORE the body: wrong roles get FORBIDDEN even with an invalid body
        for (String role : List.of("pharmacist", "admin", "cashier", "triage_nurse"))
            assertThatThrownBy(() -> rx.create(ctx("ten_r1", role, "*"), new CreateInput(null, null, null, null), "k-role-" + role)).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> rx.create(doc, new CreateInput(enc, List.of(line("m", 1)), " ", "SIG"), "k-nolic")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> rx.create(doc, new CreateInput(enc, List.of(line("m", 1)), "LIC", null), "k-nosig")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> rx.create(doc, new CreateInput("no-such-consult", List.of(line("m", 1)), "LIC", "SIG"), "k-noenc")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        assertThatThrownBy(() -> rx.create(doc, new CreateInput(enc, List.of(), "LIC", "SIG"), "k-nolines")).isInstanceOf(StockException.class);
        assertThatThrownBy(() -> rx.create(doc, new CreateInput(enc, List.of(line("m", 0)), "LIC", "SIG"), "k-qty0")).isInstanceOf(StockException.class);
        assertThatThrownBy(() -> rx.create(doc, new CreateInput(enc, List.of(line("m", 1)), "LIC", "SIG"), null)).isInstanceOf(StockException.class);   // Idempotency-Key required
        Rx.Order o = order(doc, enc, "k-ok", line("m1", 5), line("m2", 7));
        assertThat(o.state()).isEqualTo(Rx.State.ORDERED);
        assertThat(o.encounterId()).isEqualTo(enc);
        assertThat(o.patientId()).isEqualTo("pat-" + enc);                                                   // taken from the consultation, never from the request
        assertThat(o.prescriberLicenceNumber()).isEqualTo("LIC-001");
        assertThat(o.signatureRef()).isEqualTo("SIG-REF-1");
        assertThat(o.lines()).extracting(Rx.Line::quantityOrdered).containsExactly(5, 7);
        assertThat(AUDIT).anySatisfy(a -> assertThat(a).contains("ten_r1|u-clinician|GENERATE_DOCUMENT|" + o.id()));
        // idempotent replay returns the same order; a different body is a conflict; a replay re-checks the facility
        assertThat(order(doc, enc, "k-ok", line("m1", 5), line("m2", 7)).id()).isEqualTo(o.id());
        assertThat(count(doc, "select count(*) from orders_medication.rx_order where tenant_id = 'ten_r1'")).isEqualTo(1);
        assertThatThrownBy(() -> order(doc, enc, "k-ok", line("m1", 6))).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT));
        assertThatThrownBy(() -> order(ctx("ten_r1", "clinician", "fac_other"), enc, "k-ok", line("m1", 5), line("m2", 7))).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
    }

    // ---- the main story -----------------------------------------------------------------------------------------------------------
    @Test
    void orderVerifyPartialDispenseSecondDispenseStockAndInvoiceAreExact() {
        TenantContext admin = ctx("ten_r2", "admin", "*"), doc = ctx("ten_r2", "clinician", "*"), ph = ctx("ten_r2", "pharmacist", "*");
        String lotId = lot(admin, "fac_r2", "ACT", 100);
        String enc = consult("ten_r2", "fac_r2");
        Rx.Order o = order(doc, enc, "s-1", line(lotId, 30));
        assertThat(onHand(admin, lotId)).as("saving the consultation and ordering never touch stock").isEqualTo(100);
        // not verified yet: dispensing is refused
        assertThatThrownBy(() -> rx.dispense(ph, o.id(), o.version(), List.of(new DispenseItem(0, 10)), "d-0")).isInstanceOfSatisfying(StockException.class, e -> {
            assertThat(e.kind()).isEqualTo(Kind.CONFLICT);
            assertThat(e.getMessage()).contains("pharmacist-verified");
        });
        // only a pharmacist verifies
        for (String role : List.of("clinician", "admin", "cashier")) assertThatThrownBy(() -> rx.verify(ctx("ten_r2", role, "*"), o.id(), o.version())).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        Rx.Order v = rx.verify(ph, o.id(), o.version());
        assertThat(v.state()).isEqualTo(Rx.State.PHARMACIST_VERIFIED);
        assertThat(v.verifiedBy()).isEqualTo("u-pharmacist");
        assertThat(onHand(admin, lotId)).isEqualTo(100);
        // only a pharmacist dispenses
        for (String role : List.of("clinician", "admin")) assertThatThrownBy(() -> rx.dispense(ctx("ten_r2", role, "*"), o.id(), v.version(), List.of(new DispenseItem(0, 10)), "d-r-" + role)).isInstanceOf(StockException.class);
        // partial dispensing: 10 of 30
        var d1 = rx.dispense(ph, o.id(), v.version(), List.of(new DispenseItem(0, 10)), "d-1");
        assertThat(d1.order().state()).isEqualTo(Rx.State.PARTIALLY_DISPENSED);
        assertThat(d1.dispensings()).singleElement().satisfies(d -> {
            assertThat(d.quantity()).isEqualTo(10);
            assertThat(d.kind()).isEqualTo(Rx.DispensingKind.DISPENSE);
            assertThat(d.billingRef()).startsWith("rxbill:");
        });
        assertThat(onHand(admin, lotId)).isEqualTo(90);
        assertThat(d1.order().lines().get(0).quantityDispensed()).isEqualTo(10);
        String bill1 = d1.dispensings().get(0).billingRef();
        assertThat(BILLED.get(bill1)).containsExactly(10, 1);                                               // the invoice line carries exactly the supplied quantity
        // replay of the same Idempotency-Key: nothing is supplied or billed again
        var again = rx.dispense(ph, o.id(), v.version(), List.of(new DispenseItem(0, 10)), "d-1");
        assertThat(again.replay()).isTrue();
        assertThat(onHand(admin, lotId)).isEqualTo(90);
        assertThat(BILLED.get(bill1)).containsExactly(10, 1);
        assertThatThrownBy(() -> rx.dispense(ph, o.id(), v.version(), List.of(new DispenseItem(0, 11)), "d-1")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT));
        // a stale If-Match is refused (optimistic concurrency)
        assertThatThrownBy(() -> rx.dispense(ph, o.id(), v.version(), List.of(new DispenseItem(0, 5)), "d-stale")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.PRECONDITION_FAILED));
        // more than what is left is refused
        assertThatThrownBy(() -> rx.dispense(ph, o.id(), d1.order().version(), List.of(new DispenseItem(0, 21)), "d-over")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.getMessage()).contains("only 20 left"));
        // second dispensing: the remaining 20
        var d2 = rx.dispense(ph, o.id(), d1.order().version(), List.of(new DispenseItem(0, 20)), "d-2");
        assertThat(d2.order().state()).isEqualTo(Rx.State.DISPENSED);
        assertThat(onHand(admin, lotId)).isEqualTo(70);
        assertThat(BILLED.get(d2.dispensings().get(0).billingRef())).containsExactly(20, 1);
        assertThat(rx.dispensings(ph, o.id(), null, 10).items()).extracting(Rx.Dispensing::quantity).containsExactly(10, 20);
        assertThat(count(admin, "select count(*) from orders_medication.stock_movement where tenant_id = 'ten_r2' and lot_id = ? and kind = 'dispense'", lotId)).isEqualTo(2);
        assertThat(count(admin, "select coalesce(sum(-quantity), 0) from orders_medication.stock_movement where tenant_id = 'ten_r2' and lot_id = ? and kind = 'dispense'", lotId)).isEqualTo(30);
        // nothing left to dispense and a done order is not dispensable again
        assertThatThrownBy(() -> rx.dispense(ph, o.id(), d2.order().version(), List.of(new DispenseItem(0, 1)), "d-3")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.CONFLICT));
        assertThat(AUDIT).anySatisfy(a -> assertThat(a).contains("DISPENSE_INVENTORY").contains(o.id()));
    }

    @Test
    void whenStockRunsShortOnlyTheActualQuantityIsSuppliedAndBilledAndAShortfallIsRecorded() {
        TenantContext admin = ctx("ten_r3", "admin", "*"), doc = ctx("ten_r3", "clinician", "*"), ph = ctx("ten_r3", "pharmacist", "*");
        String lotId = lot(admin, "fac_r3", "ACT", 5);
        Rx.Order v = verified(doc, ph, consult("ten_r3", "fac_r3"), "sh-1", line(lotId, 12));
        var r = rx.dispense(ph, v.id(), v.version(), List.of(new DispenseItem(0, 12)), "sh-d1");
        assertThat(r.dispensings().get(0).quantity()).isEqualTo(5);
        assertThat(r.dispensings().get(0).requested()).isEqualTo(12);
        assertThat(r.missing()).isEqualTo(7);
        assertThat(r.order().state()).isEqualTo(Rx.State.PARTIALLY_DISPENSED);
        assertThat(r.order().lines().get(0).remaining()).isEqualTo(7);
        assertThat(onHand(admin, lotId)).isZero();
        assertThat(BILLED.get(r.dispensings().get(0).billingRef())[0]).isEqualTo(5);
        assertThat(count(admin, "select count(*) from orders_medication.stock_shortfall where tenant_id = 'ten_r3' and missing = 7")).isEqualTo(1);
        // nothing at all in stock: nothing is recorded as supplied
        assertThatThrownBy(() -> rx.dispense(ph, v.id(), r.order().version(), List.of(new DispenseItem(0, 7)), "sh-d2")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.CONFLICT));
        assertThat(count(admin, "select count(*) from orders_medication.rx_dispensing where tenant_id = 'ten_r3'")).isEqualTo(1);
    }

    // ---- reject, amend, cancel -----------------------------------------------------------------------------------------------------
    @Test
    void aRejectedOrderReturnsToThePrescriberWhoAloneAmendsItAndTheEarlierVersionIsKept() {
        TenantContext doc = ctx("ten_r4", "clinician", "*"), ph = ctx("ten_r4", "pharmacist", "*"), admin = ctx("ten_r4", "admin", "*");
        Rx.Order o = order(doc, consult("ten_r4", "fac_r4"), "am-1", line("lotX", 3));
        assertThatThrownBy(() -> rx.reject(ph, o.id(), o.version(), " ")).isInstanceOf(StockException.class);       // a reason is required
        Rx.Order rej = rx.reject(ph, o.id(), o.version(), "dose unclear");
        assertThat(rej.state()).isEqualTo(Rx.State.REJECTED);
        assertThat(rej.rejectReason()).isEqualTo("dose unclear");
        // a pharmacist (or anyone but the prescriber) cannot amend
        for (TenantContext c : List.of(ph, admin))
            assertThatThrownBy(() -> rx.amend(c, o.id(), rej.version(), new RxService.AmendInput(List.of(line("lotX", 4)), "LIC-002", "SIG-2"))).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> rx.amend(doc, o.id(), rej.version(), new RxService.AmendInput(List.of(line("lotX", 4)), "", "SIG-2"))).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        Rx.Order am = rx.amend(doc, o.id(), rej.version(), new RxService.AmendInput(List.of(line("lotX", 4)), "LIC-002", "SIG-2"));
        assertThat(am.state()).isEqualTo(Rx.State.ORDERED);
        assertThat(am.rejectReason()).isNull();
        assertThat(am.lines()).singleElement().satisfies(l -> assertThat(l.quantityOrdered()).isEqualTo(4));
        assertThat(am.prescriberLicenceNumber()).isEqualTo("LIC-002");
        assertThat(count(doc, "select count(*) from orders_medication.rx_order_revision where tenant_id = 'ten_r4' and order_id = ? and snapshot::text like '%LIC-001%'", o.id())).isEqualTo(1);
        // once verified the order can no longer be amended
        Rx.Order v = rx.verify(ph, o.id(), am.version());
        assertThatThrownBy(() -> rx.amend(doc, o.id(), v.version(), new RxService.AmendInput(List.of(line("lotX", 9)), "LIC-002", "SIG-2"))).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.CONFLICT));
        // cancel: prescriber only, with a reason, and not after something was supplied
        assertThatThrownBy(() -> rx.cancel(ph, o.id(), v.version(), "x")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        Rx.Order c = rx.cancel(doc, o.id(), v.version(), "patient declined");
        assertThat(c.state()).isEqualTo(Rx.State.CANCELLED);
        assertThatThrownBy(() -> rx.verify(ph, o.id(), c.version())).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.CONFLICT));
        TenantContext adm = ctx("ten_r4", "admin", "*");
        String lotId = lot(adm, "fac_r4", "ACT", 50);
        Rx.Order part = verified(doc, ph, consult("ten_r4", "fac_r4"), "am-2", line(lotId, 10));
        var d = rx.dispense(ph, part.id(), part.version(), List.of(new DispenseItem(0, 4)), "am-d");
        assertThatThrownBy(() -> rx.cancel(doc, part.id(), d.order().version(), "late")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.CONFLICT));
    }

    // ---- return ------------------------------------------------------------------------------------------------------------------
    @Test
    void stockIsReversedOnlyThroughAnAuditedReturnTransaction() {
        TenantContext admin = ctx("ten_r5", "admin", "*"), doc = ctx("ten_r5", "clinician", "*"), ph = ctx("ten_r5", "pharmacist", "*");
        String lotId = lot(admin, "fac_r5", "ACT", 40);
        Rx.Order v = verified(doc, ph, consult("ten_r5", "fac_r5"), "rt-1", line(lotId, 10));
        var d = rx.dispense(ph, v.id(), v.version(), List.of(new DispenseItem(0, 10)), "rt-d");
        assertThat(onHand(admin, lotId)).isEqualTo(30);
        assertThatThrownBy(() -> rx.returnItems(doc, v.id(), d.order().version(), List.of(new ReturnItem(0, 2, "r")), "rt-x")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> rx.returnItems(ph, v.id(), d.order().version(), List.of(new ReturnItem(0, 2, " ")), "rt-y")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> rx.returnItems(ph, v.id(), d.order().version(), List.of(new ReturnItem(0, 11, "r")), "rt-z")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.getMessage()).contains("only 10 can be returned"));
        var r = rx.returnItems(ph, v.id(), d.order().version(), List.of(new ReturnItem(0, 4, "patient returned unopened")), "rt-1r");
        assertThat(onHand(admin, lotId)).isEqualTo(34);
        assertThat(r.dispensings()).singleElement().satisfies(x -> {
            assertThat(x.kind()).isEqualTo(Rx.DispensingKind.RETURN);
            assertThat(x.quantity()).isEqualTo(4);
            assertThat(x.reason()).isEqualTo("patient returned unopened");
        });
        assertThat(r.order().lines().get(0).quantityReturned()).isEqualTo(4);
        assertThat(count(admin, "select count(*) from orders_medication.stock_movement where tenant_id = 'ten_r5' and lot_id = ? and kind = 'return' and quantity = 4", lotId)).isEqualTo(1);
        assertThat(AUDIT).anySatisfy(a -> assertThat(a).contains("DISPENSE_INVENTORY").contains("Returned 4"));
        // replay adds nothing
        assertThat(rx.returnItems(ph, v.id(), d.order().version(), List.of(new ReturnItem(0, 4, "patient returned unopened")), "rt-1r").replay()).isTrue();
        assertThat(onHand(admin, lotId)).isEqualTo(34);
        // only 6 can still be returned
        assertThatThrownBy(() -> rx.returnItems(ph, v.id(), r.order().version(), List.of(new ReturnItem(0, 7, "r")), "rt-2")).isInstanceOf(StockException.class);
        // the ledger is append-only: no update or delete of movements or dispensing records
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("update orders_medication.stock_movement set quantity = 99 where tenant_id = 'ten_r5'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("update orders_medication.rx_dispensing set quantity = 99 where tenant_id = 'ten_r5'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("delete from orders_medication.rx_dispensing where tenant_id = 'ten_r5'"))).isInstanceOf(Exception.class);
    }

    // ---- isolation and the double-billing guard -----------------------------------------------------------------------------------------
    @Test
    void tenantsAndFacilitiesAreIsolatedAndTheDatabaseRefusesABillingKeyUsedTwice() {
        TenantContext a = ctx("ten_r6", "admin", "*"), doc = ctx("ten_r6", "clinician", "fac_r6"), ph = ctx("ten_r6", "pharmacist", "fac_r6");
        String lotId = lot(a, "fac_r6", "ACT", 20);
        Rx.Order v = verified(doc, ph, consult("ten_r6", "fac_r6"), "iso-1", line(lotId, 6));
        var d = rx.dispense(ph, v.id(), v.version(), List.of(new DispenseItem(0, 6)), "iso-d");
        // another tenant sees nothing (RLS) and cannot read it by id
        TenantContext other = ctx("ten_r7", "clinician", "*");
        assertThat(count(other, "select count(*) from orders_medication.rx_order")).isZero();
        assertThat(count(other, "select count(*) from orders_medication.rx_dispensing")).isZero();
        assertThatThrownBy(() -> rx.get(other, v.id())).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        assertThat(rx.list(other, null, null, null, null, 10).items()).isEmpty();
        // another facility of the same tenant is refused
        TenantContext otherFacility = ctx("ten_r6", "clinician", "fac_zzz");
        assertThatThrownBy(() -> rx.get(otherFacility, v.id())).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        assertThat(rx.list(otherFacility, null, null, null, null, 10).items()).isEmpty();
        assertThat(rx.list(doc, null, null, Rx.State.DISPENSED, null, 10).items()).extracting(Rx.Order::id).contains(v.id());
        // a second record with the same billing key is refused by the database (the double-billing guard)
        String billing = d.dispensings().get(0).billingRef();
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into orders_medication.rx_dispensing (tenant_id, id, order_id, line_no, facility_id, kind, quantity, requested, stock_ref, billing_ref, actor, occurred_at) "
                + "values ('ten_r6', 'dup-1', ?, 0, 'fac_r6', 'dispense', 1, 1, 'rxd:other', ?, 'x', now())", v.id(), billing))).isInstanceOf(Exception.class);
        // a tenant cannot write another tenant's order
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into orders_medication.rx_order (tenant_id, id, facility_id, patient_id, encounter_id, state, prescriber_id, prescriber_licence_number, signature_ref, created_by, created_at, updated_at) "
                + "values ('ten_r6', 'evil', 'f', 'p', 'e', 'ordered', 'x', 'L', 'S', 'x', now(), now())"))).isInstanceOf(Exception.class);
        // the database itself refuses a native order without licence and signature, and an unverified 'dispensed' native order
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into orders_medication.rx_order (tenant_id, id, facility_id, patient_id, encounter_id, state, prescriber_id, created_by, created_at, updated_at) "
                + "values ('ten_r6', 'nolic', 'f', 'p', 'e', 'ordered', 'x', 'x', now(), now())"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into orders_medication.rx_order (tenant_id, id, facility_id, patient_id, encounter_id, state, prescriber_id, prescriber_licence_number, signature_ref, created_by, created_at, updated_at) "
                + "values ('ten_r6', 'unver', 'f', 'p', 'e', 'dispensed', 'x', 'L', 'S', 'x', now(), now())"))).isInstanceOf(Exception.class);
    }

    // ---- the pharmacy worklist hand-off ------------------------------------------------------------------------------------------------
    @Test
    void theWorklistDispensesOnlyThroughAPharmacistVerifiedOrderOfTheSameConsultation() {
        TenantContext admin = ctx("ten_r8", "admin", "*"), doc = ctx("ten_r8", "clinician", "*"), ph = ctx("ten_r8", "pharmacist", "*");
        String lotId = lot(admin, "fac_r8", "ACT", 50);
        String enc = consult("ten_r8", "fac_r8");
        // no order: refused, and nothing moves
        assertThatThrownBy(() -> rx.dispenseForConsultation(ph, "fac_r8", enc, lotId, 5, "rx:item-1", "dispense:item-1")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.getMessage()).contains("pharmacist-verified"));
        // an order that is only ordered is not enough
        Rx.Order o = order(doc, enc, "wl-1", line(lotId, 8));
        assertThatThrownBy(() -> rx.dispenseForConsultation(ph, "fac_r8", enc, lotId, 5, "rx:item-1", "dispense:item-1")).isInstanceOf(StockException.class);
        assertThat(onHand(admin, lotId)).isEqualTo(50);
        Rx.Order v = rx.verify(ph, o.id(), o.version());
        assertThatThrownBy(() -> rx.dispenseForConsultation(doc, "fac_r8", enc, lotId, 5, "rx:item-1", "dispense:item-1")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        var d = rx.dispenseForConsultation(ph, "fac_r8", enc, lotId, 5, "rx:item-1", "dispense:item-1");
        assertThat(d.deducted()).isEqualTo(5);
        assertThat(onHand(admin, lotId)).isEqualTo(45);
        assertThat(rx.get(ph, v.id()).state()).isEqualTo(Rx.State.PARTIALLY_DISPENSED);
        assertThat(rx.dispensings(ph, v.id(), null, 10).items()).singleElement().satisfies(x -> assertThat(x.billingRef()).isEqualTo("dispense:item-1"));   // the worklist's own invoice key is recorded
        var replay = rx.dispenseForConsultation(ph, "fac_r8", enc, lotId, 5, "rx:item-1", "dispense:item-1");
        assertThat(replay.replay()).isTrue();
        assertThat(onHand(admin, lotId)).isEqualTo(45);
        var d2 = rx.dispenseForConsultation(ph, "fac_r8", enc, lotId, 9, "rx:item-2", "dispense:item-2");     // asks for 9, only 3 are left on the order
        assertThat(d2.deducted()).isEqualTo(3);
        assertThat(rx.get(ph, v.id()).state()).isEqualTo(Rx.State.DISPENSED);
    }

    // ---- RBAC audit (fix/rbac-audit) ----------------------------------------------------------------------------------------------
    @Test
    void anotherClinicianCannotAmendAndThePrescriberCannotVerifyTheirOwnPrescription() {
        TenantContext doc = ctx("ten_r9", "clinician", "*"), ph = ctx("ten_r9", "pharmacist", "*");
        TenantContext otherDoc = new TenantContext("ten_r9", Set.of("*"), "u-other-clinician", Set.of("clinician"), false);
        TenantContext dual = new TenantContext("ten_r9", Set.of("*"), "u-dual", Set.of("clinician", "pharmacist"), false);
        Rx.Order o = order(doc, consult("ten_r9", "fac_r9"), "sod-1", line("lotS", 2));
        Rx.Order rej = rx.reject(ph, o.id(), o.version(), "dose unclear");
        assertThatThrownBy(() -> rx.amend(otherDoc, o.id(), rej.version(), new RxService.AmendInput(List.of(line("lotS", 4)), "LIC-9", "SIG-9")))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThat(rx.amend(doc, o.id(), rej.version(), new RxService.AmendInput(List.of(line("lotS", 4)), "LIC-9", "SIG-9")).prescriberId()).isEqualTo("u-clinician");
        // maker-checker: a user holding both roles cannot verify the prescription they wrote
        Rx.Order mine = order(dual, consult("ten_r9", "fac_r9"), "sod-2", line("lotS", 1));
        assertThatThrownBy(() -> rx.verify(dual, mine.id(), mine.version()))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThat(rx.verify(ph, mine.id(), mine.version()).state()).isEqualTo(Rx.State.PHARMACIST_VERIFIED);
    }

    /** Pharmacy audit (standalone pharmacy): a pharmacist enters a paper prescription (walk-in or registered patient); it is verified (by the same pharmacist) and dispensed as usual. */
    @Test
    void aPharmacistEntersAnExternalPrescriptionThatIsVerifiedAndDispensedAsUsual() {
        TenantContext admin = ctx("ten_r13", "admin", "*"), ph = ctx("ten_r13", "pharmacist", "fac_r13"), doc = ctx("ten_r13", "clinician", "*");
        String lotId = lot(admin, "fac_r13", "AMOX", 50);
        java.time.LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);
        var walkIn = new RxService.ExternalInput("fac_r13", null, "Jean Mballa", "Dr A. Nkoulou", "ONMC-1234", "Clinique du Lac", today.minusDays(2), List.of(line(lotId, 21)));
        Rx.Order o = rx.createExternal(ph, walkIn, "ext-1");
        assertThat(o.origin()).isEqualTo(Rx.Origin.EXTERNAL);
        assertThat(o.state()).isEqualTo(Rx.State.ORDERED);
        assertThat(o.walkIn()).isTrue();
        assertThat(o.patientId()).isEqualTo(Rx.WALK_IN_PREFIX + o.id());
        assertThat(o.encounterId()).isEqualTo(Rx.EXTERNAL_ENCOUNTER_PREFIX + o.id());
        assertThat(o.prescriberLicenceNumber()).isEqualTo("ONMC-1234");
        assertThat(o.external()).isEqualTo(new Rx.External("Dr A. Nkoulou", "Clinique du Lac", today.minusDays(2), "Jean Mballa"));
        assertThat(rx.createExternal(ph, walkIn, "ext-1").id()).as("idempotent").isEqualTo(o.id());
        assertThat(rx.get(ph, o.id()).external().walkInName()).isEqualTo("Jean Mballa");
        // the pharmacist who transcribed it verifies it (the prescriber is outside), and dispenses; a walk-in posts no patient invoice line
        Rx.Order v = rx.verify(ph, o.id(), o.version());
        assertThat(v.state()).isEqualTo(Rx.State.PHARMACIST_VERIFIED);
        var d = rx.dispense(ph, o.id(), v.version(), List.of(new DispenseItem(0, 21)), "ext-d1");
        assertThat(d.order().state()).isEqualTo(Rx.State.DISPENSED);
        assertThat(d.dispensings()).singleElement().satisfies(x -> assertThat(x.billingRef()).isNull());
        assertThat(onHand(admin, lotId)).isEqualTo(29);
        // a registered patient: dispensing bills the patient as for any prescription
        Rx.Order reg = rx.createExternal(ph, new RxService.ExternalInput("fac_r13", "pat-ext-1", null, "Dr B", null, null, today, List.of(line(lotId, 4))), "ext-2");
        assertThat(reg.walkIn()).isFalse();
        var dr = rx.dispense(ph, reg.id(), rx.verify(ph, reg.id(), reg.version()).version(), List.of(new DispenseItem(0, 4)), "ext-d2");
        assertThat(dr.dispensings().get(0).billingRef()).startsWith("rxbill:");
        // an external prescription is never amended by a clinician (reject it and enter it again)
        Rx.Order third = rx.createExternal(ph, new RxService.ExternalInput("fac_r13", null, "Paul", "Dr D", null, null, today, List.of(line(lotId, 2))), "ext-3");
        Rx.Order rejected = rx.reject(ph, third.id(), third.version(), "illegible dose");
        assertThatThrownBy(() -> rx.amend(doc, third.id(), rejected.version(), new RxService.AmendInput(List.of(line(lotId, 2)), "LIC", "SIG")))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.CONFLICT));
        // validation and roles
        for (var bad : List.of(
                new RxService.ExternalInput("fac_r13", "pat-1", "Both", "Dr", null, null, today, List.of(line(lotId, 1))),
                new RxService.ExternalInput("fac_r13", null, null, "Dr", null, null, today, List.of(line(lotId, 1))),
                new RxService.ExternalInput("fac_r13", null, "W", "", null, null, today, List.of(line(lotId, 1))),
                new RxService.ExternalInput("fac_r13", null, "W", "Dr", null, null, null, List.of(line(lotId, 1))),
                new RxService.ExternalInput("fac_r13", null, "W", "Dr", null, null, today.plusDays(5), List.of(line(lotId, 1))),
                new RxService.ExternalInput("fac_r13", null, "W", "Dr", null, null, today.minusYears(2), List.of(line(lotId, 1))),
                new RxService.ExternalInput("fac_r13", null, "W", "Dr", null, null, today, List.of())))
            assertThatThrownBy(() -> rx.createExternal(ph, bad, "ext-bad-" + bad.hashCode())).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> rx.createExternal(ph, new RxService.ExternalInput("fac_other", null, "W", "Dr", null, null, today, List.of(line(lotId, 1))), "ext-fac"))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        for (String role : List.of("clinician", "cashier", "triage_nurse", "pharmacy_assistant"))
            assertThatThrownBy(() -> rx.createExternal(ctx("ten_r13", role, "*"), walkIn, "ext-r-" + role)).as(role).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThat(rx.createExternal(admin, new RxService.ExternalInput("fac_r13", null, "Admin entry", "Dr C", null, null, today, List.of(line(lotId, 1))), "ext-admin").state()).isEqualTo(Rx.State.ORDERED);
    }
}
