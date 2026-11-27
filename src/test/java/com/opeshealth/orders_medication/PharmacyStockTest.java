package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.orders_medication.application.DispenseConsumer;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.orders_medication.application.StockService.ReceiveInput;
import com.opeshealth.orders_medication.domain.Dispensing;
import com.opeshealth.orders_medication.domain.Shortfall;
import com.opeshealth.orders_medication.domain.StockLot;
import com.opeshealth.orders_medication.domain.StockLot.Category;
import com.opeshealth.orders_medication.domain.StockLot.Form;
import com.opeshealth.orders_medication.domain.StockMovement;
import com.opeshealth.orders_medication.infrastructure.JdbcStockRepository;
import com.opeshealth.orders_medication.infrastructure.OutboxDispenseFeed;
import com.opeshealth.orders_medication.infrastructure.OutboxStockEvents;
import com.opeshealth.outpatient_clinical.application.EncounterService;
import com.opeshealth.outpatient_clinical.domain.Encounter;
import com.opeshealth.outpatient_clinical.domain.Encounter.ClinicianRole;
import com.opeshealth.outpatient_clinical.infrastructure.JdbcOutpatientRepository;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcOutboxReader;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.json.JsonMapper;

/** Pharmacy stock on real PostgreSQL as the NOBYPASSRLS app role, including the cross-module flow encounter.recorded -> stock deduction. */
class PharmacyStockTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static StockService stock;
    private static DispenseConsumer consumer;
    private static PatientService patients;
    private static EncounterService encounters;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PharmacyStockTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE st_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_s' || g, 'S' || g FROM generate_series(1, 13) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("st_login", "postgres"), "st_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var repo = new JdbcStockRepository(app);
        var events = new OutboxStockEvents(app);
        stock = new StockService(tx, repo, events, new JdbcIdempotencyKeys(app), CLOCK);
        consumer = new DispenseConsumer(tx, repo, new OutboxDispenseFeed(new JdbcOutboxReader(tx, app), JsonMapper.builder().build()), events);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        encounters = new EncounterService(tx, new JdbcOutpatientRepository(app), new PatientAccessPatientDirectory(patients), new OutboxOutpatientEvents(app), new JdbcIdempotencyKeys(app), CLOCK);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }
    private static TenantContext system(String tenant) { return new TenantContext(tenant, Set.of("*"), "system:stock-consumer", Set.of(DispenseConsumer.SYSTEM_ROLE), false); }

    private static ReceiveInput rec(String fac, String name, String batch, LocalDate expiry, int qty, int min) {
        return new ReceiveInput(fac, name, "generic " + name, Category.ANTIMALARIAL, Form.TABLET, "strips", qty, min, batch, expiry);
    }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    private static void encounterWith(TenantContext c, String facility, List<Encounter.PrescribedItem> rx, String key) {
        Patient p = patients.register(c, facility, new Patient(null, null, null, null, "Stock Patient " + key, 30, Patient.Gender.MALE, "+237600000050", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
        encounters.record(c, new EncounterService.EncounterInput(p.id(), null, "Dr Stock", ClinicianRole.DOCTOR, "Fever", "n", "Malaria", null, null, List.of(), rx, false, null, null, null), key);
    }

    private static Encounter.PrescribedItem item(String lotId, int qty) { return new Encounter.PrescribedItem(lotId, "Med", "1", "BD", 3, qty, "i"); }

    // ---- pure rules -------------------------------------------------------------------------------------------------------
    @Test
    void deductionMatchesTheTypeScriptClampAndOnlyAddsTheShortfall() {
        for (int stock = 0; stock <= 40; stock += 3) {
            for (int qty = 0; qty <= 45; qty += 4) {
                var plan = Dispensing.plan(stock, qty);
                assertThat(stock - plan.deduct()).as("stock=%d qty=%d".formatted(stock, qty)).isEqualTo(Math.max(0, stock - qty));   // TypeScript: item.stockQuantity = Math.max(0, stock - qty)
                assertThat(plan.deduct() + plan.missing()).isEqualTo(qty);
            }
        }
        assertThatThrownBy(() -> Dispensing.plan(-1, 1)).isInstanceOf(StockLot.StockValidationException.class);
    }

    @Test
    void lowStockAndFefoFollowThePharmacyScreenRules() {
        var a = new StockLot("a", null, "A", "", Category.ANALGESIC, Form.TABLET, "u", 10, "b1", LocalDate.of(2027, 5, 1), 10, 1);
        var b = new StockLot("b", null, "B", "", Category.ANALGESIC, Form.TABLET, "u", 10, "b2", LocalDate.of(2027, 1, 1), 11, 1);
        assertThat(a.isLow()).isTrue();          // <= threshold, as in PharmacyInventory.tsx:78
        assertThat(b.isLow()).isFalse();
        assertThat(StockLot.fefo(List.of(a, b))).extracting(StockLot::id).containsExactly("b", "a");
        assertThat(a.isExpiredOn(LocalDate.of(2027, 5, 2))).isTrue();
        assertThat(a.isExpiredOn(LocalDate.of(2027, 5, 1))).isFalse();
    }

    // ---- receiving stock ----------------------------------------------------------------------------------------------------
    @Test
    void receivingCreatesLotsRestocksSameBatchAndRejectsAChangedExpiry() {
        TenantContext c = ctx("ten_s1", "admin", "*");
        StockLot lot = stock.receive(c, rec("fac_p1", "Coartem 20/120", "B-100", LocalDate.of(2027, 6, 30), 50, 10), "r1");
        assertThat(lot.onHand()).isEqualTo(50);
        StockLot again = stock.receive(c, rec("fac_p1", "COARTEM 20/120", "B-100", LocalDate.of(2027, 6, 30), 25, 10), "r2");   // name matches case-insensitively
        assertThat(again.id()).isEqualTo(lot.id());
        assertThat(again.onHand()).isEqualTo(75);
        assertThatThrownBy(() -> stock.receive(c, rec("fac_p1", "Coartem 20/120", "B-100", LocalDate.of(2028, 1, 1), 5, 10), "r3"))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));          // TypeScript silently overwrote the expiry
        assertThat(stock.get(c, lot.id()).expiryDate()).isEqualTo(LocalDate.of(2027, 6, 30));
        assertThat(stock.receive(c, rec("fac_p1", "Coartem 20/120", "B-200", LocalDate.of(2028, 1, 1), 5, 10), "r4").id()).isNotEqualTo(lot.id());   // new batch = new lot
        assertThat(stock.receive(c, rec("fac_p2", "Coartem 20/120", "B-100", LocalDate.of(2027, 6, 30), 5, 10), "r5").id()).isNotEqualTo(lot.id());   // other facility = other lot
        var ledger = stock.movements(c, lot.id(), null, 10).items();
        assertThat(ledger).extracting(StockMovement::quantity).containsExactly(25, 50);                                        // newest first
        assertThat(ledger).extracting(StockMovement::balanceAfter).containsExactly(75, 50);
        // idempotent retry returns the same lot without a second receipt
        assertThat(stock.receive(c, rec("fac_p1", "COARTEM 20/120", "B-100", LocalDate.of(2027, 6, 30), 25, 10), "r2").onHand()).isEqualTo(75);   // identical request, same key
        assertThatThrownBy(() -> stock.receive(c, rec("fac_p1", "COARTEM 20/120", "B-100", LocalDate.of(2027, 6, 30), 26, 10), "r2")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT));
        assertThat(count(c, "select count(*) from orders_medication.stock_movement where lot_id = ?", lot.id())).isEqualTo(2);
    }

    @Test
    void receivingValidatesAndEnforcesRoleAndFacility() {
        TenantContext c = ctx("ten_s2", "admin", "*");
        for (ReceiveInput bad : List.of(rec("f", "X", "B", LocalDate.of(2027, 1, 1), 0, 1), rec("f", "X", "B", LocalDate.of(2027, 1, 1), -5, 1), rec("f", " ", "B", LocalDate.of(2027, 1, 1), 1, 1),
                rec("f", "X", " ", LocalDate.of(2027, 1, 1), 1, 1), rec("f", "X", "B", LocalDate.of(2027, 1, 1), 1, -1))) {
            assertThatThrownBy(() -> stock.receive(c, bad, null)).as(bad.toString()).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        }
        assertThatThrownBy(() -> stock.receive(ctx("ten_s2", "patient", "*"), rec("f", "X", "B", LocalDate.of(2027, 1, 1), 1, 1), null)).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> stock.receive(ctx("ten_s2", "saas_admin", "*"), rec("f", "X", "B", LocalDate.of(2027, 1, 1), 1, 1), null)).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> stock.receive(ctx("ten_s2", "admin", "fac_other"), rec("f", "X", "B", LocalDate.of(2027, 1, 1), 1, 1), null)).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        assertThat(count(c, "select count(*) from orders_medication.stock_lot")).as("rejected calls wrote nothing").isZero();
    }

    // ---- the cross-module flow --------------------------------------------------------------------------------------------
    @Test
    void savingAConsultationNeverDeductsStockAndTheDispenseCarriesTheClampAndTheShortfall() {
        TenantContext c = ctx("ten_s3", "clinician", "*");
        TenantContext ph = ctx("ten_s3", "pharmacist", "*");
        StockLot act = stock.receive(c, rec("fac_e2e", "ACT", "A-1", LocalDate.now().plusYears(1), 30, 5), "e1");
        StockLot para = stock.receive(c, rec("fac_e2e", "Paracetamol", "P-1", LocalDate.now().plusYears(1), 100, 5), "e2");
        encounterWith(c, "fac_e2e", List.of(item(act.id(), 24), item(act.id(), 10), item(para.id(), 9), item("no-such-lot", 3)), "enc-1");
        var r = consumer.drain(system("ten_s3"), 50);
        assertThat(r.events()).isEqualTo(1);
        assertThat(r.movements()).isZero();
        assertThat(r.shortfalls()).isZero();
        // W1 (D1017): the event is consumed and NOTHING is deducted, no ledger entry and no shortfall appear
        assertThat(stock.get(c, act.id()).onHand()).isEqualTo(30);
        assertThat(stock.get(c, para.id()).onHand()).isEqualTo(100);
        assertThat(stock.movements(c, act.id(), null, 10).items()).extracting(StockMovement::kind).containsExactly(StockMovement.Kind.RECEIPT);
        assertThat(stock.shortfalls(c, Shortfall.Status.OPEN, null, 10).items()).isEmpty();
        // replays do nothing: the offset has advanced and the processed-event table guards a reset offset
        assertThat(consumer.drain(system("ten_s3"), 50).events()).isZero();
        tx.execute(system("ten_s3"), () -> app.update("update orders_medication.consumer_offset set last_at = '1970-01-01T00:00:00Z', last_event_id = '0'"));   // reset the offset (UPDATE is granted, DELETE is not)
        var replay = consumer.drain(system("ten_s3"), 50);
        assertThat(replay.events()).isEqualTo(1);
        assertThat(replay.movements()).isZero();
        assertThat(stock.get(c, para.id()).onHand()).isEqualTo(100);
        // the confirmed dispensing carries the same min(onHand, quantity) rule and records the missing quantity
        var d = stock.dispense(ph, "fac_e2e", act.id(), 34, "rxd:src-1");
        assertThat(d.deducted()).isEqualTo(30);
        assertThat(d.missing()).isEqualTo(4);
        assertThat(stock.dispense(ph, "fac_e2e", para.id(), 9, "rxd:src-2").deducted()).isEqualTo(9);
        assertThat(stock.dispense(ph, "fac_e2e", "no-such-lot", 3, "rxd:src-3").missing()).isEqualTo(3);
        assertThat(stock.get(c, act.id()).onHand()).isZero();
        assertThat(stock.get(c, para.id()).onHand()).isEqualTo(91);
        var mv = stock.movements(c, act.id(), null, 10).items();
        assertThat(mv.get(0).kind()).isEqualTo(StockMovement.Kind.DISPENSE);
        assertThat(mv.get(0).quantity()).isEqualTo(-30);
        assertThat(mv.get(0).balanceAfter()).isZero();
        var open = stock.shortfalls(c, Shortfall.Status.OPEN, null, 10).items();
        assertThat(open).hasSize(2);
        assertThat(open).extracting(Shortfall::missing).containsExactlyInAnyOrder(4, 3);
        var insufficient = open.stream().filter(sf -> sf.lotId() != null).findFirst().orElseThrow();
        assertThat(insufficient.requested()).isEqualTo(34);
        assertThat(insufficient.deducted()).isEqualTo(30);
        assertThat(insufficient.reason()).startsWith("insufficient usable stock");
        assertThat(open.stream().filter(sf -> sf.lotId() == null).findFirst().orElseThrow().reason()).contains("no stock lot");
        assertThat(count(c, "select count(*) from platform.outbox_events where event_type = 'orders_medication.stock.shortfall_recorded'")).isEqualTo(2);
        // W2: a note alone resolves nothing (refused with a problem); only the pharmacist resolves, with a typed resolution that creates stock here
        assertThatThrownBy(() -> stock.resolveShortfall(c, insufficient.id(), "recount found 4 units already dispensed on paper")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.RESOLUTION_REFUSED));
        var typed = new StockService.ResolutionInput(Shortfall.ResolutionType.VERIFIED_RECEIPT, "supplier delivery checked", "GRN-1", 4, act.id(), null);
        assertThatThrownBy(() -> stock.resolveShortfallTyped(c, insufficient.id(), typed, "sf-1")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        var resolved = stock.resolveShortfallTyped(ph, insufficient.id(), typed, "sf-1");
        assertThat(resolved.status()).isEqualTo(Shortfall.Status.RESOLVED);
        assertThat(resolved.resolvedBy()).isEqualTo("u-pharmacist");
        assertThat(resolved.resolutionType()).isEqualTo(Shortfall.ResolutionType.VERIFIED_RECEIPT);
        assertThat(stock.get(c, act.id()).onHand()).isEqualTo(4);
        assertThatThrownBy(() -> stock.resolveShortfallTyped(ph, insufficient.id(), typed, "sf-2")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.VERSION_CONFLICT));
        assertThat(stock.shortfalls(c, Shortfall.Status.OPEN, null, 10).items()).hasSize(1);
    }

    @Test
    void expiredLotsAreBlockedAndOtherFacilityLotsBecomeShortfalls() {
        TenantContext c = ctx("ten_s4", "clinician", "*");
        TenantContext ph = ctx("ten_s4", "pharmacist", "*");
        StockLot expired = stock.receive(c, rec("fac_x", "Old Stock", "O-1", LocalDate.now().minusDays(10), 20, 5), "x1");
        StockLot other = stock.receive(c, rec("fac_y", "Other Site", "Y-1", LocalDate.now().plusYears(1), 20, 5), "x2");
        encounterWith(c, "fac_x", List.of(item(expired.id(), 5), item(other.id(), 5)), "enc-x");
        consumer.drain(system("ten_s4"), 50);
        assertThat(stock.get(c, expired.id()).onHand()).isEqualTo(20);                       // saving the consultation moved nothing
        stock.dispense(ph, "fac_x", expired.id(), 5, "rxd:x-1");
        stock.dispense(ph, "fac_x", other.id(), 5, "rxd:x-2");
        assertThat(stock.get(c, expired.id()).onHand()).isEqualTo(20);                       // W2 (Q-C8): an expired lot is never deducted, not even at dispensing
        assertThat(stock.get(c, other.id()).onHand()).isEqualTo(20);                         // another facility's lot is untouched
        var open = stock.shortfalls(c, Shortfall.Status.OPEN, null, 10).items();
        assertThat(open).hasSize(2);
        assertThat(open).extracting(Shortfall::reason).anyMatch(r -> r.contains("another facility")).anyMatch(r -> r.contains("expired"));
    }

    @Test
    void theConsumerRunsOnlyAsTheSystemIdentityAndOnlyForItsTenant() {
        TenantContext a = ctx("ten_s5", "clinician", "*");
        StockLot lot = stock.receive(a, rec("fac_c", "Tenant A Med", "T-1", LocalDate.now().plusYears(1), 10, 1), "c1");
        encounterWith(a, "fac_c", List.of(item(lot.id(), 4)), "enc-c");
        assertThatThrownBy(() -> consumer.drain(a, 10)).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThat(consumer.drain(system("ten_s6"), 10).events()).as("another tenant sees none of A's events").isZero();
        assertThat(consumer.drain(system("ten_s5"), 10).events()).isEqualTo(1);
        assertThat(stock.get(a, lot.id()).onHand()).as("a consultation never deducts stock").isEqualTo(10);
    }

    // ---- lists, summary ---------------------------------------------------------------------------------------------------
    @Test
    void listSearchSortSummaryAndPagingFollowThePharmacyScreen() {
        TenantContext c = ctx("ten_s7", "admin", "*");
        stock.receive(c, new ReceiveInput("fac_l", "Zinc", "zinc generic", Category.SUPPLIES, Form.TABLET, "u", 50, 10, "Z1", LocalDate.of(2027, 3, 1)), "l1");
        stock.receive(c, new ReceiveInput("fac_l", "Amoxicillin", "amoxicillin", Category.ANTIBIOTIC, Form.TABLET, "u", 5, 10, "AM1", LocalDate.of(2026, 12, 1)), "l2");
        stock.receive(c, new ReceiveInput("fac_l", "Metformin", "metformin", Category.ANTIDIABETIC, Form.TABLET, "u", 10, 10, "M1", LocalDate.of(2027, 9, 1)), "l3");
        assertThat(stock.list(c, "", null, false, false, null, 50).items()).extracting(StockLot::name).containsExactly("Amoxicillin", "Metformin", "Zinc");   // alphabetical
        assertThat(stock.list(c, "", null, true, false, null, 50).items()).extracting(StockLot::name).containsExactly("Amoxicillin", "Zinc", "Metformin");       // FEFO: earliest expiry first
        assertThat(stock.list(c, "ZINC", null, false, false, null, 50).items()).hasSize(1);                          // name, case-insensitive
        assertThat(stock.list(c, "metformin", null, false, false, null, 50).items()).hasSize(1);                     // generic name
        assertThat(stock.list(c, "am1", null, false, false, null, 50).items()).hasSize(1);                           // batch
        assertThat(stock.list(c, "%", null, false, false, null, 50).items()).as("wildcards are literal").isEmpty();
        assertThat(stock.list(c, "", Category.ANTIBIOTIC, false, false, null, 50).items()).hasSize(1);
        assertThat(stock.list(c, "", null, false, true, null, 50).items()).extracting(StockLot::name).containsExactly("Amoxicillin", "Metformin");   // low stock: <= threshold
        var s = stock.summary(c);
        assertThat(s.lots()).isEqualTo(3);
        assertThat(s.totalUnits()).isEqualTo(65);
        assertThat(s.lowStockLots()).isEqualTo(2);
        for (boolean fefo : new boolean[] {false, true}) {
            List<String> seen = new ArrayList<>();
            String cursor = null;
            int pages = 0;
            do {
                var page = stock.list(c, "", null, fefo, false, cursor, 2);
                page.items().forEach(l -> seen.add(l.name()));
                cursor = page.nextCursor();
                pages++;
            } while (cursor != null && pages < 5);
            assertThat(seen).as("fefo=" + fefo).containsExactlyInAnyOrder("Zinc", "Amoxicillin", "Metformin");
            assertThat(pages).isEqualTo(2);
        }
    }

    // ---- isolation and database guarantees ----------------------------------------------------------------------------------
    @Test
    void tenantsAreIsolatedOnReadAndWriteAndTheLedgerIsAppendOnly() {
        TenantContext a = ctx("ten_s8", "admin", "*");
        TenantContext b = ctx("ten_s9", "admin", "*");
        StockLot lot = stock.receive(a, rec("fac_i", "Iso Med", "I-1", LocalDate.now().plusYears(1), 10, 1), "i1");
        assertThat(stock.list(b, "", null, false, false, null, 50).items()).isEmpty();
        assertThatThrownBy(() -> stock.get(b, lot.id())).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        assertThat(stock.summary(b).lots()).isZero();
        assertThat(tx.execute(b, () -> app.update("update orders_medication.stock_lot set on_hand = 999 where id = ?", lot.id()))).isZero();
        assertThatThrownBy(() -> tx.execute(b, () -> app.update("insert into orders_medication.stock_lot (tenant_id, id, name, generic_name, category, form, unit, min_threshold, batch_number, expiry_date, on_hand) "
                + "values ('ten_s8','evil','n','g','supplies','kit','u',1,'b','2030-01-01',1)"))).isInstanceOf(Exception.class);
        assertThat(app.queryForObject("select count(*) from orders_medication.stock_lot", Integer.class)).as("no tenant bound").isZero();
        // ledger is append-only for the application role; stock can never go negative
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update orders_medication.stock_movement set quantity = 99 where lot_id = ?", lot.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from orders_medication.stock_movement where lot_id = ?", lot.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update orders_medication.stock_lot set on_hand = -1 where id = ?", lot.id()))).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into orders_medication.stock_movement (tenant_id, lot_id, kind, quantity, balance_after, actor) values ('ten_s8', ?, 'dispense', 5, 5, 'x')", lot.id())))
                .isInstanceOf(DataIntegrityViolationException.class);   // a dispense must be negative
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into orders_medication.stock_lot (tenant_id, id, name, generic_name, category, form, unit, min_threshold, batch_number, expiry_date, on_hand) "
                + "values ('ten_s8','bad','n','g','sweets','kit','u',1,'b','2030-01-01',1)"))).isInstanceOf(DataIntegrityViolationException.class);   // category enum
    }

    @Test
    void manualDecrementClampsAtZeroWritesTheLedgerAndRecordsNoShortfall() {
        // D590: port of the TypeScript decrementInventory(itemId, quantity): stock = max(0, stock - quantity), no shortfall
        TenantContext c = ctx("ten_s10", "admin", "fac_m1");
        StockLot lot = stock.receive(c, rec("fac_m1", "Manual Med", "MM-1", LocalDate.now().plusYears(1), 10, 2), "m0");
        assertThat(stock.decrement(c, lot.id(), 4, "d1").onHand()).isEqualTo(6);
        assertThat(stock.decrement(c, lot.id(), 4, "d1").onHand()).isEqualTo(6);   // replay: nothing deducted again
        assertThat(stock.decrement(c, lot.id(), 50, "d2").onHand()).isZero();     // clamp at zero, as the TS does
        assertThat(stock.decrement(c, lot.id(), 1, "d3").onHand()).isZero();      // nothing left: no movement, no error
        var ledger = stock.movements(c, lot.id(), null, 10).items();
        assertThat(ledger).extracting(StockMovement::quantity).containsExactlyInAnyOrder(10, -4, -6);
        assertThat(ledger).filteredOn(m -> m.quantity() < 0).extracting(StockMovement::reference).containsExactlyInAnyOrder("manual:d1", "manual:d2");
        assertThat(stock.shortfalls(c, Shortfall.Status.OPEN, null, 10).items()).isEmpty();
    }

    @Test
    void manualDecrementValidatesRolesFacilityAndReplayAccess() {
        TenantContext c = ctx("ten_s11", "clinician", "fac_m2");
        StockLot lot = stock.receive(c, rec("fac_m2", "Guarded Med", "GM-1", LocalDate.now().plusYears(1), 10, 2), "g0");
        assertThatThrownBy(() -> stock.decrement(c, lot.id(), 0, "k")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> stock.decrement(c, lot.id(), 1, " ")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> stock.decrement(c, "nope", 1, "k")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        assertThatThrownBy(() -> stock.decrement(ctx("ten_s11", "saas_admin", "*"), lot.id(), 1, "k")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> stock.decrement(ctx("ten_s11", "pharmacist", "*"), lot.id(), 1, "k")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> stock.decrement(ctx("ten_s11", "admin", "fac_other"), lot.id(), 1, "k")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        stock.decrement(c, lot.id(), 1, "k2");
        // a replay by a caller who has since lost the facility is refused
        assertThatThrownBy(() -> stock.decrement(ctx("ten_s11", "clinician", "fac_other"), lot.id(), 1, "k2")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        // another tenant cannot see the lot
        assertThatThrownBy(() -> stock.decrement(ctx("ten_s12", "admin", "*"), lot.id(), 1, "k3")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.NOT_FOUND));
        assertThat(stock.get(c, lot.id()).onHand()).isEqualTo(9);
    }

    /** Pharmacy audit: the pharmacist reads and receives stock (with supplier, delivery note, cost, selling price and a retail category); decrements and the old /resolve stay closed to them; other desks stay out. */
    @Test
    void aPharmacistReceivesStockWithSupplierCostAndPriceAndReadsTheStock() {
        TenantContext ph = ctx("ten_s13", "pharmacist", "*");
        StockLot lot = stock.receive(ph, new ReceiveInput("fac_ph", "Baby lotion 200 ml", "", Category.PARAPHARMACY, Form.SOLUTION, "bottles", 12, 2, "PL-1", LocalDate.of(2028, 3, 1),
                "  Laborex Cameroun ", "BL-2026-0042", 1800L, 2500L), "ph-r1");
        assertThat(lot.category()).isEqualTo(Category.PARAPHARMACY);
        assertThat(lot.receipt()).isEqualTo(new StockLot.Receipt("Laborex Cameroun", "BL-2026-0042", 1800L, 2500L));
        // a restock with a new delivery note keeps the price it does not repeat; each receipt keeps its delivery note on the ledger
        StockLot again = stock.receive(ph, new ReceiveInput("fac_ph", "Baby lotion 200 ml", "", Category.PARAPHARMACY, Form.SOLUTION, "bottles", 6, 2, "PL-1", LocalDate.of(2028, 3, 1),
                null, "BL-2026-0057", null, null), "ph-r2");
        assertThat(again.onHand()).isEqualTo(18);
        assertThat(again.receipt()).isEqualTo(new StockLot.Receipt("Laborex Cameroun", "BL-2026-0057", 1800L, 2500L));
        assertThat(stock.movements(ph, lot.id(), null, 10).items()).extracting(StockMovement::reference).containsExactlyInAnyOrder("BL-2026-0042", "BL-2026-0057");
        assertThat(stock.get(ph, lot.id()).receipt().sellingPriceXaf()).isEqualTo(2500L);
        assertThat(stock.list(ph, "lotion", null, false, false, null, 10).items()).extracting(StockLot::id).containsExactly(lot.id());
        assertThat(stock.summary(ph).lots()).isEqualTo(1);
        assertThat(stock.shortfalls(ph, null, null, 10).items()).isEmpty();
        assertThat(stock.sellingPrice(ph, lot.id())).isEqualTo(2500L);
        // a receipt without the new fields is unchanged; negative prices are refused
        assertThat(stock.receive(ph, rec("fac_ph", "Quinine", "Q-1", LocalDate.of(2028, 1, 1), 5, 1), "ph-r3").receipt()).isEqualTo(StockLot.Receipt.NONE);
        assertThatThrownBy(() -> stock.receive(ph, new ReceiveInput("fac_ph", "X", "", Category.OTHER, Form.KIT, "u", 1, null, "X-1", LocalDate.of(2028, 1, 1), null, null, -1L, null), "ph-r4"))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> stock.decrement(ph, lot.id(), 1, "ph-d")).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        for (String role : List.of("cashier", "triage_nurse", "lab_technician")) {
            TenantContext other = ctx("ten_s13", role, "*");
            assertThatThrownBy(() -> stock.list(other, null, null, false, false, null, 10)).as(role).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
            assertThatThrownBy(() -> stock.receive(other, rec("fac_ph", "Y", "Y-1", LocalDate.of(2028, 1, 1), 1, 1), "ph-o-" + role)).as(role).isInstanceOfSatisfying(StockException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        }
    }
}
