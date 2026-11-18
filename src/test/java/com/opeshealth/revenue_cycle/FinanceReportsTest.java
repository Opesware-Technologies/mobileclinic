package com.opeshealth.revenue_cycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.application.FinanceReportsService;
import com.opeshealth.revenue_cycle.application.GeneralLedgerService;
import com.opeshealth.revenue_cycle.application.GeneralLedgerService.Line;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.FinanceStatements;
import com.opeshealth.revenue_cycle.infrastructure.JdbcFinanceReportsRepository;
import com.opeshealth.revenue_cycle.infrastructure.JdbcGeneralLedgerRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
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

/** Finance reports on real PostgreSQL as the NOBYPASSRLS app role. Golden numbers on SYNTHETIC data (account codes and amounts are test values, not accounting advice). */
class FinanceReportsTest {
    private static EmbeddedPostgres pg;
    private static FinanceReportsService svc;
    private static final ZoneId DOUALA = ZoneId.of("Africa/Douala");
    private static final LocalDate AS_OF = LocalDate.parse("2026-06-30");

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(FinanceReportsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE fr_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_f1', 'F1'), ('ten_f2', 'F2')");
            invoice(s, "A", "2026-06-20", 1000, null, "unpaid");
            invoice(s, "B", "2026-05-15", 2000, "pol-1", "unpaid");
            invoice(s, "C", "2026-04-10", 3000, "pol-1", "partial");
            invoice(s, "D", "2026-03-05", 4000, "pol-2", "unpaid");
            invoice(s, "E", "2026-01-01", 5000, null, "unpaid");
            invoice(s, "F", "2026-01-01", 0, null, "paid");
            claim(s, "B", 2000);
            claim(s, "C", 3000);
            s.execute("INSERT INTO revenue_cycle.claim_response (tenant_id, id, claim_id, fhir_status, outcome, disposition, payment_xaf, adjudication, source, recorded_by, created_at) VALUES "
                    + "('ten_f1', 'r-B', 'cl-B', 'active', 'error', 'not covered', 0, '[]', 'manual', 'u', '2026-06-01T10:00:00Z'),"
                    + "('ten_f1', 'r-C', 'cl-C', 'active', 'complete', 'partial cover', 1000, '[]', 'manual', 'u', '2026-06-01T10:00:00Z')");
            s.execute("INSERT INTO revenue_cycle.payment (tenant_id, id, payment_number, invoice_id, amount, method, reference, paid_at, recorded_by_actor) VALUES "
                    + "('ten_f1', 'p1', 'P1', 'inv-A', 500, 'cash', '', '2026-06-20T09:00:00Z', 'u'), ('ten_f1', 'p2', 'P2', 'inv-A', 300, 'mobile_money', 'm1', '2026-06-20T10:00:00Z', 'u'),"
                    + "('ten_f1', 'p3', 'P3', 'inv-A', 200, 'cash', '', '2026-06-20T23:30:00Z', 'u')");
            s.execute("INSERT INTO revenue_cycle.refund (tenant_id, id, payment_id, invoice_id, amount, reason, status, requested_by, requested_at, decided_by, decided_at, decision_reason) VALUES "
                    + "('ten_f1', 'rf1', 'p1', 'inv-A', 100, 'overcharge', 'approved', 'u1', '2026-06-21T08:00:00Z', 'u2', '2026-06-21T10:00:00Z', 'checked')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("fr_login", "postgres"), "fr_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new FinanceReportsService(tx, new JdbcFinanceReportsRepository(app));
        var gl = new GeneralLedgerService(tx, new JdbcGeneralLedgerRepository(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
        var maker = ctx("admin", "maker");
        var checker = ctx("admin", "checker");
        gl.createAccount(maker, "1000", "Cash", "asset", "a1");
        gl.createAccount(maker, "2000", "Payables", "liability", "a2");
        gl.createAccount(maker, "3000", "Capital", "equity", "a3");
        gl.createAccount(maker, "4000", "Fees", "revenue", "a4");
        gl.createAccount(maker, "5000", "Salaries", "expense", "a5");
        String[][] entries = {{"2026-01-05", "1000", "3000", "100000"}, {"2026-02-10", "1000", "4000", "60000"}, {"2026-03-15", "5000", "1000", "25000"}, {"2026-04-01", "5000", "2000", "10000"}};
        int k = 0;
        for (String[] e : entries) {
            var d = gl.propose(maker, LocalDate.parse(e[0]), "synthetic " + k, List.of(new Line(e[1], "debit", Long.parseLong(e[3])), new Line(e[2], "credit", Long.parseLong(e[3]))), "e" + k++);
            gl.approve(checker, d.id(), d.etag(), null);
        }
        gl.propose(maker, LocalDate.parse("2026-02-11"), "draft, never posted", List.of(new Line("1000", "debit", 999), new Line("4000", "credit", 999)), "draft");
    }

    private static void invoice(Statement s, String id, String day, long balance, String policy, String status) throws java.sql.SQLException {
        long total = Math.max(balance, 1000);
        s.execute("INSERT INTO revenue_cycle.invoice (tenant_id, id, invoice_number, patient_id, patient_name, issued_at, due_date, status, subtotal, tax, discount, total_amount, balance_due, insurance_policy_id, created_by_actor) VALUES "
                + "('ten_f1', 'inv-" + id + "', 'INV-" + id + "', 'pt', 'Synthetic', '" + day + "T12:00:00Z', '" + day + "', '" + status + "', " + (total + 100) + ", 0, 100, " + total + ", " + balance + ", "
                + (policy == null ? "NULL" : "'" + policy + "'") + ", 'u')");
    }

    private static void claim(Statement s, String inv, long total) throws java.sql.SQLException {
        s.execute("INSERT INTO revenue_cycle.claim (tenant_id, id, claim_number, patient_id, invoice_id, fhir_status, claim_type, claim_use, priority, insurer_name, total_xaf, diagnoses, items, created_by, created_at, version) VALUES "
                + "('ten_f1', 'cl-" + inv + "', 'CL-" + inv + "', 'pt', 'inv-" + inv + "', 'active', 'institutional', 'claim', 'normal', 'Synthetic Insurer', " + total + ", '[]', '[]', 'u', '2026-05-20T10:00:00Z', 1)");
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String role, String actor) { return new TenantContext("ten_f1", Set.of("*"), actor, Set.of(role), false); }

    @Test
    void bucketsAreInclusiveAtTheirUpperBound() {
        assertThat(List.of(-5L, 0L, 30L, 31L, 60L, 61L, 90L, 91L, 120L, 121L).stream().map(FinanceStatements::bucket).toList()).containsExactly(0, 0, 0, 1, 1, 2, 2, 3, 3, 4);
    }

    @Test
    void arAgeingGoldenNumbersOverallAndByPayer() {
        var r = svc.ageing(ctx("admin", "a"), AS_OF, DOUALA);
        assertThat(r.total().buckets()).containsExactly(1000L, 2000L, 3000L, 4000L, 5000L);
        assertThat(r.total().total()).isEqualTo(15000);
        assertThat(r.total().invoices()).isEqualTo(5);
        assertThat(r.byPayer()).extracting(FinanceStatements.AgeingRow::payer).containsExactly("Insurance (no claim)", "Self-pay", "Synthetic Insurer");
        assertThat(r.byPayer().get(0).buckets()).containsExactly(0L, 0L, 0L, 4000L, 0L);
        assertThat(r.byPayer().get(1).buckets()).containsExactly(1000L, 0L, 0L, 0L, 5000L);
        assertThat(r.byPayer().get(2).buckets()).containsExactly(0L, 2000L, 3000L, 0L, 0L);
        // an earlier as-of date leaves out invoices issued after it
        assertThat(svc.ageing(ctx("admin", "a"), LocalDate.parse("2026-03-31"), DOUALA).total().total()).isEqualTo(9000);
    }

    @Test
    void ledgerStatementsGoldenNumbers() {
        var tb = svc.trialBalance(ctx("admin", "a"), AS_OF);
        assertThat(tb.totalDebit()).isEqualTo(170000);
        assertThat(tb.totalCredit()).isEqualTo(170000);
        assertThat(tb.balanced()).isTrue();
        assertThat(tb.rows().get(0).balanceDebit()).isEqualTo(135000);   // cash 160000 - 25000; the draft entry is not counted
        var pl = svc.profitLoss(ctx("saas_admin", "s"), LocalDate.parse("2026-02-01"), LocalDate.parse("2026-03-31"));
        assertThat(pl.totalRevenue()).isEqualTo(60000);
        assertThat(pl.totalExpenses()).isEqualTo(25000);
        assertThat(pl.netResult()).isEqualTo(35000);
        var bs = svc.balanceSheet(ctx("admin", "a"), AS_OF);
        assertThat(bs.totalAssets()).isEqualTo(135000);
        assertThat(bs.totalLiabilities()).isEqualTo(10000);
        assertThat(bs.totalEquity()).isEqualTo(100000);
        assertThat(bs.currentEarnings()).isEqualTo(25000);
        assertThat(bs.balanced()).isTrue();
        var early = svc.balanceSheet(ctx("admin", "a"), LocalDate.parse("2026-02-28"));
        assertThat(early.totalAssets()).isEqualTo(160000);
        assertThat(early.currentEarnings()).isEqualTo(60000);
        assertThat(early.balanced()).isTrue();
    }

    @Test
    void dailyCashUsesTheLocalDayAndNetsApprovedRefunds() {
        var r = svc.dailyCash(ctx("admin", "a"), LocalDate.parse("2026-06-01"), AS_OF, DOUALA);
        assertThat(r.collections()).extracting(c -> c.day() + " " + c.method() + " " + c.amount())
                .containsExactly("2026-06-20 cash 500", "2026-06-20 mobile_money 300", "2026-06-21 cash 200");   // 23:30 UTC is 00:30 next day in Douala
        assertThat(r.totalCollected()).isEqualTo(1000);
        assertThat(r.totalRefunded()).isEqualTo(100);
        assertThat(r.net()).isEqualTo(900);
    }

    @Test
    void claimsDenialsAndTax() {
        var d = svc.denials(ctx("admin", "a"), LocalDate.parse("2026-01-01"), AS_OF, DOUALA);
        var t = d.total();
        assertThat(List.of(t.claims(), t.answered(), t.paidInFull(), t.partial(), t.denied())).containsExactly(2, 2, 0, 1, 1);
        assertThat(List.of(t.claimed(), t.paid(), t.shortfall())).containsExactly(5000L, 1000L, 4000L);
        assertThat(d.topReasons()).extracting(FinanceReportsService.ReasonRow::reason).containsExactlyInAnyOrder("not covered", "partial cover");
        var tax = svc.tax(ctx("admin", "a"), LocalDate.parse("2026-01-01"), AS_OF, DOUALA);
        assertThat(tax.total().invoices()).isEqualTo(6);
        assertThat(tax.total().discount()).isEqualTo(600);
        var adj = svc.adjustments(ctx("admin", "a"), LocalDate.parse("2026-01-01"), AS_OF, "discount", null, 4, DOUALA);
        assertThat(adj.items()).hasSize(4);
        assertThat(adj.nextCursor()).isNotNull();
        var rest = svc.adjustments(ctx("admin", "a"), LocalDate.parse("2026-01-01"), AS_OF, "discount", adj.nextCursor(), 4, DOUALA);
        assertThat(rest.items()).hasSize(2);
        assertThat(rest.nextCursor()).isNull();
    }

    @Test
    void roleFirstAndTenantIsolation() {
        assertThatThrownBy(() -> svc.ageing(ctx("cashier", "c"), AS_OF, DOUALA)).isInstanceOfSatisfying(RevenueException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        assertThatThrownBy(() -> svc.trialBalance(ctx("clinician", "c"), AS_OF)).isInstanceOfSatisfying(RevenueException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FORBIDDEN));
        var other = new TenantContext("ten_f2", Set.of("*"), "x", Set.of("admin"), false);
        assertThat(svc.ageing(other, AS_OF, DOUALA).total().total()).isZero();
        assertThat(svc.trialBalance(other, AS_OF).rows()).isEmpty();
        var facilityOnly = new TenantContext("ten_f1", Set.of("fac-other"), "y", Set.of("admin"), false);
        assertThat(svc.ageing(facilityOnly, AS_OF, DOUALA).total().total()).isEqualTo(15000);   // organisation-wide invoices (no facility) stay visible
        assertThatThrownBy(() -> svc.dailyCash(ctx("admin", "a"), AS_OF, LocalDate.parse("2026-01-01"), DOUALA)).isInstanceOf(RevenueException.class);
    }
}
