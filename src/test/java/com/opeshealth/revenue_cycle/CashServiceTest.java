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
import com.opeshealth.revenue_cycle.application.CashService;
import com.opeshealth.revenue_cycle.application.CashService.ConventionInput;
import com.opeshealth.revenue_cycle.application.CashService.LetterInput;
import com.opeshealth.revenue_cycle.application.CashService.ShiftInput;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Billing;
import com.opeshealth.revenue_cycle.domain.Cash.*;
import com.opeshealth.revenue_cycle.infrastructure.JdbcCashRepository;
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
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Conventions, letters of guarantee (PEC) and cashier shifts on real PostgreSQL as the NOBYPASSRLS app role: rules, shift attribution of payments, RLS read+write, append-only ledgers. */
class CashServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static CashService cash;
    private static BillingService billing;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(CashServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cs_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_c' || g, 'C' || g FROM generate_series(1, 13) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cs_login", "postgres"), "cs_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var dir = new PatientAccessPatientDirectory(patients);
        var events = new OutboxRevenueEvents(app);
        var idem = new JdbcIdempotencyKeys(app);
        var cashRepo = new JdbcCashRepository(app);
        cash = new CashService(tx, cashRepo, dir, events, idem, CLOCK);
        billing = new BillingService(tx, new JdbcRevenueRepository(app), dir, events, idem, CLOCK, 81, 101, cashRepo);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role, String actor, String... fac) { return new TenantContext(tenant, Set.of(fac), actor, Set.of(role), false); }
    private static TenantContext admin(String tenant) { return ctx(tenant, "admin", "u-admin", "f1"); }

    private static Patient patient(String tenant) {
        return patients.register(admin(tenant), "f1", new Patient(null, null, null, null, "Insured Patient", 50, Patient.Gender.MALE, "+237600000099", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static ConventionInput conv(String name) {
        return new ConventionInput(name, PayerType.PRIVATE_INSURER, 5, 80, 2_000_000, Channel.PORTAL, 30, LocalDate.now().minusDays(1), LocalDate.now().plusYears(1), null, "Contact", "+237 1");
    }

    private static LetterInput letter(String pid, String convId, long ceiling, LocalDate expires) {
        return new LetterInput(pid, convId, 80, ceiling, List.of(Service.CONSULTATION, Service.LABORATORY), LocalDate.now().minusDays(1), expires, "B50", null);
    }

    private static RevenueException fail(Runnable r) {
        try { r.run(); } catch (RevenueException e) { return e; }
        throw new AssertionError("expected RevenueException");
    }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    private static Billing.Invoice invoice(String tenant, long amount) {
        var a = admin(tenant);
        return billing.createInvoice(a, new BillingService.InvoiceInput(patient(tenant).id(), LocalDate.now().plusDays(30), Billing.Status.UNPAID, List.of(new Billing.Line("Visit", 1, amount, Billing.Category.CONSULTATION)), 0, 0, null), "inv-" + System.nanoTime());
    }

    @Test
    void conventionsAndLettersAreNumberedFromSeedsAndValidated() {
        var a = admin("ten_c1");
        var c1 = cash.registerConvention(a, conv("AXA"), "k1");
        var c2 = cash.registerConvention(a, conv("CNPS"), "k2");
        int y = java.time.Year.now(java.time.ZoneOffset.UTC).getValue();
        assertThat(c1.code()).isEqualTo("CONV-CMR-" + y + "-01");
        assertThat(c2.code()).isEqualTo("CONV-CMR-" + y + "-02");
        assertThat(cash.registerConvention(a, conv("AXA"), "k1").id()).isEqualTo(c1.id());           // idempotent
        assertThat(fail(() -> cash.registerConvention(a, new ConventionInput("X", PayerType.CSU_UHC, 101, 0, 0, Channel.PORTAL, 0, LocalDate.now(), LocalDate.now(), null, null, null), "k3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> cash.registerConvention(a, new ConventionInput("X", PayerType.CSU_UHC, 1, 0, 0, Channel.PORTAL, 0, LocalDate.now().plusDays(1), LocalDate.now(), null, null, null), "k4")).kind()).isEqualTo(Kind.INVALID);
        var p = patient("ten_c1");
        var l1 = cash.issueLetter(a, letter(p.id(), c1.id(), 500_000, LocalDate.now().plusMonths(3)), "l1");
        var l2 = cash.issueLetter(a, letter(p.id(), c1.id(), 100_000, LocalDate.now().plusMonths(3)), "l2");
        assertThat(l1.pecNumber()).isEqualTo("PEC-CM-" + y + "-8841");
        assertThat(l2.pecNumber()).isEqualTo("PEC-CM-" + y + "-8842");
        assertThat(l1.payerName()).isEqualTo("AXA");
        assertThat(l1.status()).isEqualTo(LetterStatus.ACTIVE);
        assertThat(fail(() -> cash.issueLetter(a, letter(p.id(), "ghost", 1, LocalDate.now()), "l3")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> cash.issueLetter(a, new LetterInput(p.id(), c1.id(), 80, 1, List.of(), LocalDate.now(), LocalDate.now(), null, null), "l4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> cash.issueLetter(a, new LetterInput(p.id(), c1.id(), 120, 1, List.of(Service.PHARMACY), LocalDate.now(), LocalDate.now(), null, null), "l5")).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void consumptionExhaustsAtTheCeilingAndRejectsExcessExpiredAndInactiveLetters() {
        var a = admin("ten_c2");
        var c = cash.registerConvention(a, conv("AXA"), "k");
        var p = patient("ten_c2");
        var l = cash.issueLetter(a, letter(p.id(), c.id(), 100_000, LocalDate.now().plusMonths(1)), "l");
        var after = cash.consume(a, l.id(), 40_000, "INV-1");
        assertThat(after.consumedAmountXaf()).isEqualTo(40_000);
        assertThat(after.remainingXaf()).isEqualTo(60_000);
        assertThat(after.status()).isEqualTo(LetterStatus.ACTIVE);
        assertThat(fail(() -> cash.consume(a, l.id(), 60_001, null)).kind()).isEqualTo(Kind.INVALID);       // TypeScript clamped silently
        assertThat(fail(() -> cash.consume(a, l.id(), 0, null)).kind()).isEqualTo(Kind.INVALID);
        var done = cash.consume(a, l.id(), 60_000, "INV-2");
        assertThat(done.status()).isEqualTo(LetterStatus.EXHAUSTED);
        assertThat(fail(() -> cash.consume(a, l.id(), 1, null)).kind()).isEqualTo(Kind.INVALID);            // exhausted
        assertThat(count(a, "select count(*) from revenue_cycle.pec_consumption where pec_id = ?", l.id())).isEqualTo(2);
        var expired = cash.issueLetter(a, new LetterInput(p.id(), c.id(), 80, 1000, List.of(Service.PHARMACY), LocalDate.now().minusDays(10), LocalDate.now().minusDays(1), null, null), "l-exp");
        assertThat(fail(() -> cash.consume(a, expired.id(), 10, null)).kind()).isEqualTo(Kind.INVALID);     // expired
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update revenue_cycle.pec_consumption set amount_xaf = 1"))).isInstanceOf(Exception.class);   // ledger append-only
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update revenue_cycle.letter_of_guarantee set consumed_amount_xaf = 999999999 where id = ?", l.id()))).isInstanceOf(Exception.class);   // > ceiling
    }

    @Test
    void shiftsReconcileCashAndPaymentsAccrueToTheCashiersOpenShift() {
        var cashier = ctx("ten_c3", "admin", "u-cashier-1", "f1");
        var s = cash.openShift(cashier, new ShiftInput("f1", "Cashier One", "Desk 1", 50_000, null), "s1");
        int y = java.time.Year.now(java.time.ZoneOffset.UTC).getValue();
        assertThat(s.shiftCode()).startsWith("CSH-").endsWith("-01");
        assertThat(s.expectedClosingCashXaf()).isEqualTo(50_000);
        assertThat(cash.openShift(cashier, new ShiftInput("f1", "Cashier One", "Desk 1", 50_000, null), "s1").id()).isEqualTo(s.id());   // idempotent
        assertThat(fail(() -> cash.openShift(cashier, new ShiftInput("f1", "Cashier One", "Desk 2", 1, null), "s2")).kind()).isEqualTo(Kind.INVALID);   // one open shift per cashier
        var inv = invoice("ten_c3", 100_000);
        billing.recordPayment(cashier, new BillingService.PaymentInput(inv.id(), 30_000, Billing.Method.CASH, null, null), "p1");
        billing.recordPayment(cashier, new BillingService.PaymentInput(inv.id(), 20_000, Billing.Method.MOBILE_MONEY, "MTN", "TX-1"), "p2");
        billing.recordPayment(cashier, new BillingService.PaymentInput(inv.id(), 10_000, Billing.Method.MOBILE_MONEY, "Orange Money", "OM-1"), "p3");
        billing.recordPayment(cashier, new BillingService.PaymentInput(inv.id(), 5_000, Billing.Method.INSURANCE, "AXA", "V-1"), "p4");
        billing.recordPayment(cashier, new BillingService.PaymentInput(inv.id(), 5_000, Billing.Method.BANK_TRANSFER, null, "BT-1"), "p5");
        var open = cash.getShift(cashier, s.id());
        assertThat(open.cashCollectedXaf()).isEqualTo(30_000);
        assertThat(open.mtnMomoCollectedXaf()).isEqualTo(20_000);
        assertThat(open.orangeMoneyCollectedXaf()).isEqualTo(10_000);
        assertThat(open.insurancePecVouchersXaf()).isEqualTo(5_000);
        assertThat(open.expectedClosingCashXaf()).isEqualTo(80_000);        // float 50,000 + cash 30,000 (only cash is physical)
        assertThat(count(cashier, "select count(*) from revenue_cycle.payment where shift_id = ?", s.id())).isEqualTo(5);
        assertThat(fail(() -> cash.closeShift(cashier, s.id(), 80_000, " ", null)).kind()).isEqualTo(Kind.INVALID);       // sign-off required
        var closed = cash.closeShift(cashier, s.id(), 79_500, "Supervisor A", "short 500");
        assertThat(closed.status()).isEqualTo(ShiftStatus.CLOSED_VARIANCE);
        assertThat(closed.varianceXaf()).isEqualTo(-500);
        assertThat(closed.closedAt()).isNotNull();
        assertThat(fail(() -> cash.closeShift(cashier, s.id(), 80_000, "Supervisor A", null)).kind()).isEqualTo(Kind.INVALID);   // already closed
        // after closing, new payments are not attributed to any shift and a new shift can be opened
        billing.recordPayment(cashier, new BillingService.PaymentInput(inv.id(), 1_000, Billing.Method.CASH, null, null), "p6");
        assertThat(count(cashier, "select count(*) from revenue_cycle.payment where shift_id is null")).isEqualTo(1);
        var next = cash.openShift(cashier, new ShiftInput("f1", null, "Desk 1", 0, null), "s3");
        assertThat(next.shiftCode()).endsWith("-02");
        assertThat(next.cashierName()).isEqualTo("u-cashier-1");
        var balanced = cash.closeShift(cashier, next.id(), 0, "Supervisor B", null);
        assertThat(balanced.status()).isEqualTo(ShiftStatus.CLOSED_BALANCED);
        assertThat(balanced.varianceXaf()).isZero();
    }

    @Test
    void anotherCashiersPaymentsDoNotAccrueToMyShift() {
        var c1 = ctx("ten_c4", "admin", "u-c1", "f1");
        var c2 = ctx("ten_c4", "admin", "u-c2", "f1");
        var s1 = cash.openShift(c1, new ShiftInput("f1", null, "D1", 0, null), "a");
        var inv = invoice("ten_c4", 10_000);
        billing.recordPayment(c2, new BillingService.PaymentInput(inv.id(), 5_000, Billing.Method.CASH, null, null), "p");
        assertThat(cash.getShift(c1, s1.id()).cashCollectedXaf()).isZero();
        assertThat(count(c1, "select count(*) from revenue_cycle.payment where shift_id is null")).isEqualTo(1);
    }

    @Test
    void rolesTenantIsolationAndFacilityScope() {
        var a = admin("ten_c5");
        var c = cash.registerConvention(a, conv("AXA"), "k");
        var p = patient("ten_c5");
        var l = cash.issueLetter(a, letter(p.id(), c.id(), 1000, LocalDate.now().plusDays(5)), "l");
        var s = cash.openShift(a, new ShiftInput("f1", null, "D", 10, null), "s");
        var clin = ctx("ten_c5", "clinician", "u-clin", "f1");
        assertThat(fail(() -> cash.registerConvention(clin, conv("X"), "kx")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> cash.consume(clin, l.id(), 1, null)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> cash.openShift(clin, new ShiftInput("f1", null, "D", 0, null), "ky")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(cash.getLetter(clin, l.id()).id()).isEqualTo(l.id());                                  // clinicians read
        assertThat(fail(() -> cash.getShift(ctx("ten_c5", "nurse", "u-n", "f1"), s.id())).kind()).isEqualTo(Kind.FORBIDDEN);
        var other = admin("ten_c6");
        assertThat(cash.conventions(other, null, null, 10).items()).isEmpty();
        assertThat(cash.letters(other, null, null, null, 10).items()).isEmpty();
        assertThat(cash.shifts(other, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> cash.getLetter(other, l.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> cash.closeShift(other, s.id(), 0, "S", null)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into revenue_cycle.payer_convention (tenant_id, id, convention_code, payer_name, payer_type, negotiated_discount_pct, default_co_pay_pct, annual_ceiling_per_beneficiary_xaf, claim_submission_channel, payment_terms_days, valid_from, valid_until, status, created_by_actor, created_at) values ('ten_c5','x','c','n','csu_uhc',1,1,1,'PORTAL',1,now(),now(),'active','a',now())"))).isInstanceOf(Exception.class);
        var f2 = ctx("ten_c5", "admin", "u-f2", "f2");
        assertThat(cash.letters(f2, null, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> cash.getLetter(f2, l.id())).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update revenue_cycle.payer_convention set payer_name = 'changed'"))).isInstanceOf(Exception.class);   // conventions are not edited
    }

    /** Pharmacy audit: a cashier opens and closes THEIR OWN shift, finds it again as "current", and cannot close another cashier's shift; an admin still closes any shift. */
    @Test
    void aCashierOpensAndClosesTheirOwnShiftOnly() {
        var c1 = ctx("ten_c13", "cashier", "u-cash-1", "f1");
        var c2 = ctx("ten_c13", "cashier", "u-cash-2", "f1");
        assertThat(fail(() -> cash.currentShift(c1)).kind()).isEqualTo(Kind.NOT_FOUND);
        var s1 = cash.openShift(c1, new ShiftInput("f1", "Awa", "Comptoir", 20_000, null), "cs1");
        assertThat(s1.cashierActor()).isEqualTo("u-cash-1");
        assertThat(cash.currentShift(c1).id()).isEqualTo(s1.id());
        assertThat(cash.getShift(c1, CashService.CURRENT).id()).isEqualTo(s1.id());
        assertThat(cash.getShift(c1, s1.id()).id()).isEqualTo(s1.id());
        var s2 = cash.openShift(c2, new ShiftInput("f1", "Bello", "Comptoir 2", 0, null), "cs2");
        assertThat(fail(() -> cash.getShift(c1, s2.id())).kind()).isEqualTo(Kind.FORBIDDEN);   // another cashier's shift
        assertThat(cash.getShift(admin("ten_c13"), s2.id()).id()).isEqualTo(s2.id());
        assertThat(fail(() -> cash.closeShift(c2, s1.id(), 20_000, "Sup", null)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(cash.closeShift(c1, s1.id(), 20_000, "Sup", null).status()).isEqualTo(ShiftStatus.CLOSED_BALANCED);
        assertThat(fail(() -> cash.currentShift(c1)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(cash.closeShift(admin("ten_c13"), s2.id(), 0, "Sup", null).status()).isEqualTo(ShiftStatus.CLOSED_BALANCED);
        for (String role : List.of("pharmacist", "clinician", "accountant", "pharmacy_assistant")) {
            var o = ctx("ten_c13", role, "u-" + role, "f1");
            assertThat(fail(() -> cash.openShift(o, new ShiftInput("f1", null, "D", 0, null), "cs-" + role)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> cash.currentShift(o)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
        }
    }
}
