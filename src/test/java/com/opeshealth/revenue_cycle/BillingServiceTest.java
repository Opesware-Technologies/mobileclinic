package com.opeshealth.revenue_cycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.application.BillingService;
import com.opeshealth.revenue_cycle.application.BillingService.InvoiceInput;
import com.opeshealth.revenue_cycle.application.BillingService.PaymentInput;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Billing.*;
import com.opeshealth.revenue_cycle.infrastructure.JdbcRevenueRepository;
import com.opeshealth.revenue_cycle.infrastructure.OutboxRevenueEvents;
import com.opeshealth.revenue_cycle.infrastructure.PatientAccessPatientDirectory;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Invoices and payments on real PostgreSQL as the NOBYPASSRLS app role (RLS read + write, DB constraints, concurrency). */
class BillingServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static BillingService svc;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(BillingServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE bl_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_b' || g, 'B' || g FROM generate_series(1, 13) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("bl_login", "postgres"), "bl_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        svc = new BillingService(tx, new JdbcRevenueRepository(app), new PatientAccessPatientDirectory(patients), new OutboxRevenueEvents(app), new JdbcIdempotencyKeys(app), CLOCK, 81, 101);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "admin", "f1"), "f1", new Patient(null, null, null, null, "Billed Patient", 44, Patient.Gender.MALE, "+237600000090", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static InvoiceInput inv(String pid, long tax, long discount, Line... lines) {
        return new InvoiceInput(pid, LocalDate.now().plusDays(30), Status.UNPAID, List.of(lines), tax, discount, null);
    }

    private static Line line(String d, int q, long p) { return new Line(d, q, p, Category.CONSULTATION); }

    private static Invoice open(String tenant, long amount, String key) {
        var c = ctx(tenant, "admin", "f1");
        return svc.createInvoice(c, inv(patient(tenant).id(), 0, 0, line("Visit", 1, amount)), key);
    }

    private static RevenueException fail(Runnable r) {
        try { r.run(); } catch (RevenueException e) { return e; }
        throw new AssertionError("expected RevenueException");
    }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    @Test
    void totalsAreComputedByTheServerAndNumbersStartAt81() {
        var c = ctx("ten_b1", "admin", "f1");
        var p = patient("ten_b1");
        var i = svc.createInvoice(c, inv(p.id(), 500, 200, line("Consult", 2, 5000), line("Malaria test", 1, 1500)), "k1");
        int y = java.time.Year.now(java.time.ZoneOffset.UTC).getValue();
        assertThat(i.invoiceNumber()).isEqualTo("INV-" + y + "-081");
        assertThat(i.subtotal()).isEqualTo(11500);
        assertThat(i.totalAmount()).isEqualTo(11800);      // 11500 + 500 - 200
        assertThat(i.balanceDue()).isEqualTo(11800);
        assertThat(i.patientName()).isEqualTo("Billed Patient");
        assertThat(svc.createInvoice(c, inv(p.id(), 0, 0, line("x", 1, 1)), "k2").invoiceNumber()).isEqualTo("INV-" + y + "-082");
        assertThat(svc.getInvoice(c, i.id()).lines()).hasSize(2);
    }

    @Test
    void invoiceCreationIsIdempotentAndValidated() {
        var c = ctx("ten_b2", "admin", "f1");
        var p = patient("ten_b2");
        var a = svc.createInvoice(c, inv(p.id(), 0, 0, line("x", 1, 100)), "same");
        assertThat(svc.createInvoice(c, inv(p.id(), 0, 0, line("x", 1, 100)), "same").id()).isEqualTo(a.id());
        assertThat(fail(() -> svc.createInvoice(c, inv(p.id(), 0, 0, line("y", 1, 100)), "same")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.createInvoice(c, inv(p.id(), 0, 0), "k3")).kind()).isEqualTo(Kind.INVALID);                              // no lines
        assertThat(fail(() -> svc.createInvoice(c, inv(p.id(), 0, 999, line("z", 1, 100)), "k4")).kind()).isEqualTo(Kind.INVALID);          // discount > subtotal
        assertThat(fail(() -> svc.createInvoice(c, new InvoiceInput(p.id(), LocalDate.now(), Status.PAID, List.of(line("z", 1, 1)), 0, 0, null), "k5")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.createInvoice(c, inv("ghost", 0, 0, line("z", 1, 1)), "k6")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(count(c, "select count(*) from revenue_cycle.invoice")).isEqualTo(1);
    }

    @Test
    void paymentsMoveTheInvoiceFromUnpaidToPartialToPaidAndOverpaymentIsRejected() {
        var c = ctx("ten_b3", "admin", "f1");
        var i = open("ten_b3", 10000, "k");
        var p1 = svc.recordPayment(c, new PaymentInput(i.id(), 4000, Method.CASH, null, null), "p1");
        int y = java.time.Year.now(java.time.ZoneOffset.UTC).getValue();
        assertThat(p1.paymentNumber()).isEqualTo("PAY-" + y + "-101");
        var mid = svc.getInvoice(c, i.id());
        assertThat(mid.status()).isEqualTo(Status.PARTIAL);
        assertThat(mid.balanceDue()).isEqualTo(6000);
        assertThat(fail(() -> svc.recordPayment(c, new PaymentInput(i.id(), 6001, Method.CASH, null, null), "p2")).kind()).isEqualTo(Kind.INVALID);   // overpayment
        svc.recordPayment(c, new PaymentInput(i.id(), 6000, Method.MOBILE_MONEY, "MTN", "TX-1"), "p3");
        var done = svc.getInvoice(c, i.id());
        assertThat(done.status()).isEqualTo(Status.PAID);
        assertThat(done.balanceDue()).isZero();
        assertThat(fail(() -> svc.recordPayment(c, new PaymentInput(i.id(), 1, Method.CASH, null, null), "p4")).kind()).isEqualTo(Kind.INVALID);       // already paid
        assertThat(svc.payments(c, i.id(), null, 10).items()).hasSize(2);
    }

    @Test
    void paymentIsIdempotentAndExternalReferencesAreUnique() {
        var c = ctx("ten_b4", "admin", "f1");
        var i = open("ten_b4", 10000, "k");
        var pay = new PaymentInput(i.id(), 1000, Method.MOBILE_MONEY, "Orange", "REF-9");
        var a = svc.recordPayment(c, pay, "same");
        assertThat(svc.recordPayment(c, pay, "same").id()).isEqualTo(a.id());
        assertThat(svc.getInvoice(c, i.id()).balanceDue()).isEqualTo(9000);                                                                           // applied once
        assertThat(fail(() -> svc.recordPayment(c, pay, "other-key")).kind()).isEqualTo(Kind.INVALID);                                                 // same reference again
        assertThat(fail(() -> svc.recordPayment(c, new PaymentInput(i.id(), 10, Method.BANK_TRANSFER, null, " "), "k9")).kind()).isEqualTo(Kind.INVALID);   // non-cash needs a reference
        assertThat(svc.getInvoice(c, i.id()).balanceDue()).isEqualTo(9000);
    }

    @Test
    void concurrentPaymentsCannotOverpayAnInvoice() throws Exception {
        var c = ctx("ten_b5", "admin", "f1");
        var i = open("ten_b5", 1000, "k");
        var pool = Executors.newFixedThreadPool(2);
        List<Callable<Boolean>> jobs = new ArrayList<>();
        for (int n = 0; n < 2; n++) {
            final int id = n;
            jobs.add(() -> {
                try {
                    svc.recordPayment(c, new PaymentInput(i.id(), 600, Method.CASH, null, null), "conc-" + id);
                    return true;
                } catch (RevenueException e) {
                    return false;
                }
            });
        }
        var results = pool.invokeAll(jobs);
        pool.shutdown();
        int ok = 0;
        for (var f : results) if (f.get()) ok++;
        assertThat(ok).isEqualTo(1);
        assertThat(svc.getInvoice(c, i.id()).balanceDue()).isEqualTo(400);
        assertThat(count(c, "select count(*) from revenue_cycle.payment")).isEqualTo(1);
    }

    @Test
    void databaseRefusesInconsistentMoneyAndFinancialRecordsAreAppendOnly() {
        var c = ctx("ten_b6", "admin", "f1");
        var i = open("ten_b6", 1000, "k");
        svc.recordPayment(c, new PaymentInput(i.id(), 100, Method.CASH, null, null), "p");
        assertThat(count(c, "select count(*) from revenue_cycle.invoice where total_amount = subtotal + tax - discount")).isEqualTo(1);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update revenue_cycle.invoice set balance_due = 5000 where id = ?", i.id()))).isInstanceOf(Exception.class);   // balance > total
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update revenue_cycle.payment set amount = 1"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from revenue_cycle.payment"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update revenue_cycle.invoice_line set unit_price = 1"))).isInstanceOf(Exception.class);
    }

    @Test
    void rolesTenantIsolationAndFacilityScope() {
        var c = ctx("ten_b7", "admin", "f1");
        var i = open("ten_b7", 1000, "k");
        assertThat(fail(() -> svc.createInvoice(ctx("ten_b7", "clinician", "f1"), inv("x", 0, 0, line("a", 1, 1)), "k1")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.recordPayment(ctx("ten_b7", "clinician", "f1"), new PaymentInput(i.id(), 1, Method.CASH, null, null), "k2")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.getInvoice(ctx("ten_b7", "clinician", "f1"), i.id())).kind()).isEqualTo(Kind.FORBIDDEN);     // feat/rbac-tightening: clinicians no longer read invoices
        assertThat(svc.getInvoice(ctx("ten_b7", "cashier", "f1"), i.id()).id()).isEqualTo(i.id());
        assertThat(fail(() -> svc.getInvoice(ctx("ten_b7", "nurse", "f1"), i.id())).kind()).isEqualTo(Kind.FORBIDDEN);
        var other = ctx("ten_b8", "admin", "f1");
        assertThat(svc.invoices(other, null, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> svc.getInvoice(other, i.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.recordPayment(other, new PaymentInput(i.id(), 1, Method.CASH, null, null), "k3")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into revenue_cycle.sequence_counter (tenant_id, facility_id, name, year, next_value) values ('ten_b7','f1','x',2020,1)"))).isInstanceOf(Exception.class);
        var f2 = ctx("ten_b7", "admin", "f2");
        assertThat(svc.invoices(f2, null, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> svc.getInvoice(f2, i.id())).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }

    @Test
    void invoiceListPagesWithCursor() {
        var c = ctx("ten_b9", "admin", "f1");
        var p = patient("ten_b9");
        for (int n = 0; n < 5; n++) svc.createInvoice(c, inv(p.id(), 0, 0, line("v" + n, 1, 100)), "k" + n);
        var first = svc.invoices(c, p.id(), null, null, 2);
        var second = svc.invoices(c, p.id(), null, first.nextCursor(), 2);
        var third = svc.invoices(c, p.id(), null, second.nextCursor(), 2);
        assertThat(first.items()).hasSize(2);
        assertThat(third.items()).hasSize(1);
        assertThat(third.nextCursor()).isNull();
        var ids = new java.util.HashSet<String>();
        for (var pg : List.of(first, second, third)) pg.items().forEach(x -> ids.add(x.id()));
        assertThat(ids).hasSize(5);
    }

    @Test
    void patientInvoiceListIsRoleGatedTenantIsolatedAndFacilityScoped() {
        var c = ctx("ten_b12", "admin", "f1");
        var a = open("ten_b12", 1000, "k12a");
        open("ten_b12", 2000, "k12b");
        assertThat(svc.invoicesOfPatient(c, a.patientId(), null, 50).items()).extracting(Invoice::id).containsExactly(a.id());
        assertThat(fail(() -> svc.invoicesOfPatient(ctx("ten_b12", "clinician", "f1"), a.patientId(), null, 50)).kind()).isEqualTo(Kind.FORBIDDEN);   // feat/rbac-tightening
        assertThat(svc.invoicesOfPatient(ctx("ten_b12", "saas_admin", "f1"), a.patientId(), null, 50).items()).hasSize(1);
        // role check precedes everything, even for a missing patient
        for (String role : List.of("cashier", "patient")) {
            assertThat(fail(() -> svc.invoicesOfPatient(ctx("ten_b12", role, "f1"), a.patientId(), null, 50)).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.invoicesOfPatient(ctx("ten_b12", role, "f1"), "missing", null, 50)).kind()).isEqualTo(Kind.FORBIDDEN);
        }
        assertThat(fail(() -> svc.invoicesOfPatient(c, "missing", null, 50)).kind()).isEqualTo(Kind.NOT_FOUND);
        // tenant isolation: another tenant's admin cannot see this patient
        assertThat(fail(() -> svc.invoicesOfPatient(ctx("ten_b13", "admin", "f1"), a.patientId(), null, 50)).kind()).isEqualTo(Kind.NOT_FOUND);
        // facility scope: same tenant, caller without access to the patient's facility
        assertThat(fail(() -> svc.invoicesOfPatient(ctx("ten_b12", "admin", "f2"), a.patientId(), null, 50)).kind()).isIn(Kind.FACILITY_FORBIDDEN, Kind.NOT_FOUND);
        // cursor pagination stays inside the one patient: two more invoices for the same patient, pages of 2
        svc.createInvoice(c, inv(a.patientId(), 0, 0, line("Visit", 1, 300)), "k12c");
        svc.createInvoice(c, inv(a.patientId(), 0, 0, line("Visit", 1, 400)), "k12d");
        var p1 = svc.invoicesOfPatient(c, a.patientId(), null, 2);
        assertThat(p1.items()).hasSize(2);
        assertThat(p1.nextCursor()).isNotNull();
        var p2 = svc.invoicesOfPatient(c, a.patientId(), p1.nextCursor(), 2);
        var seen = new ArrayList<Invoice>(p1.items());
        seen.addAll(p2.items());
        assertThat(seen).hasSize(3).allMatch(x -> x.patientId().equals(a.patientId()));
        assertThat(seen.stream().map(Invoice::id).distinct().count()).isEqualTo(3);
        assertThat(p2.nextCursor()).isNull();
    }

    @Test
    void accountantGetsFinancialFieldsOnlyAndReadsPendingReconciliations() {
        var admin = ctx("ten_b11", "admin", "f1");
        var acc = ctx("ten_b11", "accountant", "*");
        var pt = patient("ten_b11");
        var tariffLine = new Line("Consultation generale", 1, 5_000, Category.CONSULTATION, false, "CONS-01", null);
        var i = svc.createInvoice(admin, inv(pt.id(), 0, 0, tariffLine, new Line("Suspected malaria, febrile 3 days", 1, 2_000, Category.LAB)), "proj-1");
        var full = svc.getInvoice(admin, i.id());
        assertThat(full.patientName()).isEqualTo("Billed Patient");
        var fin = svc.getInvoice(acc, i.id());
        assertThat(fin.patientName()).isNull();                                                          // patient display id only
        assertThat(fin.patientId()).isEqualTo(pt.id());
        assertThat(fin.invoiceNumber()).isEqualTo(full.invoiceNumber());
        assertThat(fin.totalAmount()).isEqualTo(7_000);
        assertThat(fin.balanceDue()).isEqualTo(full.balanceDue());
        assertThat(fin.lines().get(0).description()).isEqualTo("Consultation generale");                 // tariff name kept
        assertThat(fin.lines().get(0).tariffCode()).isEqualTo("CONS-01");
        assertThat(fin.lines().get(1).description()).isEqualTo("lab").doesNotContain("malaria");         // free text with clinical content withheld
        assertThat(fin.lines().get(1).total()).isEqualTo(2_000);
        assertThat(svc.invoices(acc, null, null, null, 10).items()).allSatisfy(x -> assertThat(x.patientName()).isNull());
        var both = new TenantContext("ten_b11", Set.of("*"), "u-both", Set.of("accountant", "cashier"), false);   // union of roles: cashier keeps the full view
        assertThat(svc.getInvoice(both, i.id()).patientName()).isEqualTo("Billed Patient");
        assertThat(com.opeshealth.revenue_cycle.application.FinanceProjection.financeOnly(acc)).isTrue();
        assertThat(com.opeshealth.revenue_cycle.application.FinanceProjection.financeOnly(both)).isFalse();
        // pending reconciliations: readable by the accountant (dashboard tile), still refused to others; reconciling stays admin
        var money = new com.opeshealth.revenue_cycle.application.MoneyControls(tx, app, new JdbcRevenueRepository(app), null, new JdbcIdempotencyKeys(app), CLOCK, false);
        assertThat(money.unreconciled(acc, 10).items()).isNotNull();
        assertThat(fail(() -> money.unreconciled(ctx("ten_b11", "cashier", "f1"), 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> money.reconcile(acc, "x", "ref", null, "k")).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    /** Pharmacy audit: the cashier issues an invoice, including to a walk-in customer (no patient record, no insurance); other desks still cannot. */
    @Test
    void aCashierInvoicesARegisteredPatientOrAWalkInCustomer() {
        var cashier = ctx("ten_b13", "cashier", "f1");
        var p = patient("ten_b13");
        Line otc = new Line("Paracetamol 500 mg x 20", 2, 500, Category.PHARMACY);
        var registered = svc.createInvoice(cashier, inv(p.id(), 0, 0, otc), "wi-1");
        assertThat(registered.walkIn()).isFalse();
        assertThat(registered.patientName()).isEqualTo("Billed Patient");
        var walkIn = svc.createInvoice(cashier, new InvoiceInput(null, LocalDate.now(), Status.UNPAID, List.of(otc), 0, 0, null, null, "  Comptoir client ", "f1"), "wi-2");
        assertThat(walkIn.walkIn()).isTrue();
        assertThat(walkIn.patientId()).isEqualTo(com.opeshealth.revenue_cycle.domain.Billing.WALK_IN_PREFIX + walkIn.id());
        assertThat(walkIn.patientName()).isEqualTo("Comptoir client");
        assertThat(walkIn.facilityId()).isEqualTo("f1");
        assertThat(walkIn.totalAmount()).isEqualTo(1000);
        assertThat(svc.createInvoice(cashier, new InvoiceInput(null, LocalDate.now(), Status.UNPAID, List.of(otc), 0, 0, null, null, "  Comptoir client ", "f1"), "wi-2").id()).isEqualTo(walkIn.id());
        // payable like any invoice
        assertThat(svc.recordPayment(cashier, new PaymentInput(walkIn.id(), 1000, Method.CASH, null, null), "wi-pay").amount()).isEqualTo(1000);
        assertThat(svc.getInvoice(cashier, walkIn.id()).status()).isEqualTo(Status.PAID);
        // validation: a name and a facility, no insurance, no walk-in id posing as a patient, a facility the caller may use
        assertThat(fail(() -> svc.createInvoice(cashier, new InvoiceInput(null, LocalDate.now(), Status.UNPAID, List.of(otc), 0, 0, null, null, " ", "f1"), "wi-3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.createInvoice(cashier, new InvoiceInput(null, LocalDate.now(), Status.UNPAID, List.of(otc), 0, 0, null, null, "X", null), "wi-4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.createInvoice(cashier, new InvoiceInput(null, LocalDate.now(), Status.UNPAID, List.of(otc), 0, 0, "pol-1", null, "X", "f1"), "wi-5")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.createInvoice(cashier, inv(walkIn.patientId(), 0, 0, otc), "wi-6")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.createInvoice(cashier, new InvoiceInput(null, LocalDate.now(), Status.UNPAID, List.of(otc), 0, 0, null, null, "X", "f9"), "wi-7")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        for (String role : List.of("pharmacist", "clinician", "accountant", "pharmacy_assistant", "triage_nurse"))
            assertThat(fail(() -> svc.createInvoice(ctx("ten_b13", role, "f1"), new InvoiceInput(null, LocalDate.now(), Status.UNPAID, List.of(otc), 0, 0, null, null, "X", "f1"), "wi-r-" + role)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
    }
}
