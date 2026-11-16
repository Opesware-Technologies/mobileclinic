package com.opeshealth.revenue_cycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.application.CreditNoteService;
import com.opeshealth.revenue_cycle.application.CreditNoteService.Proposal;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.application.TariffLedgerService;
import com.opeshealth.revenue_cycle.infrastructure.JdbcTariffRepository;
import com.opeshealth.revenue_cycle.infrastructure.OutboxRevenueEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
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

/** Credit notes / voids (module 51): never edit or delete, maker-checker, frozen snapshot, reversing journal. Synthetic data. */
class CreditNoteTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static CreditNoteService svc;
    private static final List<String> AUDITED = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(CreditNoteTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cn_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_c' || g, 'C' || g FROM generate_series(1, 3) g");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cn_login", "postgres"), "cn_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var idem = new JdbcIdempotencyKeys(app);
        var ledger = new TariffLedgerService(tx, new JdbcTariffRepository(app), new OutboxRevenueEvents(app), idem, Clock.systemUTC());
        svc = new CreditNoteService(tx, app, ledger, idem, Clock.systemUTC()).withAudit((c, f, a, e, d) -> AUDITED.add(a + "|" + e));
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String t, String role, String actor) { return new TenantContext(t, Set.of("*"), actor, Set.of(role), false); }
    private static RevenueException fail(Runnable r) { try { r.run(); } catch (RevenueException e) { return e; } throw new AssertionError("expected RevenueException"); }

    private static void invoice(String t, String id, long total) {
        owner.update("insert into revenue_cycle.invoice (tenant_id, id, facility_id, invoice_number, patient_id, patient_name, issued_at, due_date, status, subtotal, tax, discount, total_amount, balance_due, created_by_actor) values (?,?,'f1',?,'p1','Test Patient',now(),current_date,'unpaid',?,0,0,?,?,'u')",
                t, id, "INV-" + id, total, total, total);
    }

    private static Proposal prop(String inv, String kind, Long amt) { return new Proposal(inv, kind, amt, "billing error", "7071", "Revenue", "4111", "Receivables"); }

    @Test
    void partialAndVoidCreditNotesAreLinkedFrozenApprovedByAnotherAdminAndPostAJournal() {
        invoice("ten_c1", "i1", 10000);
        var maker = ctx("ten_c1", "cashier", "mk");
        var cn = svc.propose(maker, prop("i1", "credit", 4000L), "k1");
        assertThat(cn.status()).isEqualTo("draft");
        assertThat(cn.noteNumber()).isEqualTo("CN-INV-i1-1");
        assertThat(cn.invoiceSnapshot()).contains("\"total_amount\": 10000");
        assertThat(svc.propose(maker, prop("i1", "credit", 4000L), "k1").id()).isEqualTo(cn.id());
        assertThat(fail(() -> svc.propose(maker, prop("i1", "credit", 7000L), "k2")).getMessage()).contains("6000");
        assertThat(fail(() -> svc.approve(ctx("ten_c1", "admin", "mk"), cn.id(), null)).kind()).isEqualTo(Kind.SEPARATION_OF_DUTIES);
        assertThat(fail(() -> svc.approve(maker, cn.id(), null)).kind()).isEqualTo(Kind.FORBIDDEN);
        var checker = ctx("ten_c1", "admin", "ck");
        var ok = svc.approve(checker, cn.id(), "ok");
        assertThat(ok.status()).isEqualTo("approved");
        assertThat(ok.appliedRef()).isNotBlank();
        assertThat(owner.queryForObject("select amount_xaf || ':' || account_debit_code || ':' || account_credit_code from revenue_cycle.accounting_journal_entry where id = ?", String.class, ok.appliedRef())).isEqualTo("4000:7071:4111");
        assertThat(fail(() -> svc.approve(checker, cn.id(), null)).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        var v = svc.propose(maker, prop("i1", "void", null), "k3");
        assertThat(v.amountXaf()).isEqualTo(6000);
        assertThat(svc.reject(checker, v.id(), "not needed").status()).isEqualTo("rejected");
        assertThat(fail(() -> svc.reject(checker, v.id(), "again")).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(svc.propose(maker, prop("i1", "void", null), "k4").amountXaf()).isEqualTo(6000);   // rejected credit is released
        assertThat(owner.queryForObject("select status || balance_due from revenue_cycle.invoice where id = 'i1'", String.class)).isEqualTo("unpaid10000");   // the invoice itself is never edited
        assertThatThrownBy(() -> tx.execute(checker, () -> app.update("delete from revenue_cycle.credit_note"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(checker, () -> app.update("update revenue_cycle.credit_note set amount_xaf = 1 where id = ?", cn.id()))).isInstanceOf(Exception.class);
        assertThat(AUDITED).anyMatch(a -> a.startsWith("UPDATE_TARIFF|"));
    }

    @Test
    void validationRolesAndTenantIsolation() {
        invoice("ten_c2", "i2", 500);
        var maker = ctx("ten_c2", "cashier", "mk");
        assertThat(fail(() -> svc.propose(ctx("ten_c2", "patient", "x"), null, "k")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.propose(maker, new Proposal("i2", "credit", 10L, " ", "a", "a", "b", "b"), "k")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.propose(maker, new Proposal("i2", "credit", 10L, "r", null, null, null, null), "k")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.propose(maker, prop("nope", "void", null), "k")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.propose(ctx("ten_c3", "cashier", "mk"), prop("i2", "void", null), "k")).kind()).isEqualTo(Kind.NOT_FOUND);   // other tenant cannot see the invoice
        var cn = svc.propose(maker, prop("i2", "void", null), "k9");
        assertThat(fail(() -> svc.get(ctx("ten_c3", "admin", "z"), cn.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(ctx("ten_c2", "admin", "z"), "i2", null, 10)).hasSize(1);
    }
}
