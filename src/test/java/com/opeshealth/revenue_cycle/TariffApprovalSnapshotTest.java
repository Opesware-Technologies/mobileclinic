package com.opeshealth.revenue_cycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.application.BillingService;
import com.opeshealth.revenue_cycle.application.ChargePostingService;
import com.opeshealth.revenue_cycle.application.ChargePostingService.ChargeKind;
import com.opeshealth.revenue_cycle.application.ChargePostingService.ChargeRequest;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.application.TariffLedgerService;
import com.opeshealth.revenue_cycle.application.TariffLedgerService.TariffInput;
import com.opeshealth.revenue_cycle.application.TariffLedgerService.TariffUpdate;
import com.opeshealth.revenue_cycle.domain.Billing.Line;
import com.opeshealth.revenue_cycle.domain.Billing.Method;
import com.opeshealth.revenue_cycle.domain.Billing.Status;
import com.opeshealth.revenue_cycle.domain.Tariffs.Category;
import com.opeshealth.revenue_cycle.infrastructure.JdbcCatalogueRepository;
import com.opeshealth.revenue_cycle.infrastructure.JdbcRevenueRepository;
import com.opeshealth.revenue_cycle.infrastructure.JdbcTariffRepository;
import com.opeshealth.revenue_cycle.infrastructure.OutboxRevenueEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * D1080-D1089 on real PostgreSQL as the NOBYPASSRLS application role: clinic tariffs need a second person (maker-checker), only an approved tariff prices a charge, and every
 * finalised invoice carries a pricing snapshot that the database refuses to change. All amounts are synthetic test values.
 */
class TariffApprovalSnapshotTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static TariffLedgerService svc;
    private static ChargePostingService charges;
    private static BillingService billing;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static int n = 0;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(TariffApprovalSnapshotTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE tas_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_a' || g, 'A' || g FROM generate_series(1, 12) g");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("tas_login", "postgres"), "tas_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var tariffs = new JdbcTariffRepository(app);
        var repo = new JdbcRevenueRepository(app);
        var events = new OutboxRevenueEvents(app);
        svc = new TariffLedgerService(tx, tariffs, events, new JdbcIdempotencyKeys(app), Clock.systemUTC());
        com.opeshealth.revenue_cycle.application.PatientDirectory dir = (ctx, id) -> Optional.of(new PatientSummary(id, "f1", "C1", "Test Patient", 30, "female", null, "en"));
        charges = new ChargePostingService(tx, repo, tariffs, new JdbcCatalogueRepository(app), dir, events, Clock.systemUTC(), 1);
        billing = new BillingService(tx, repo, dir, events, new JdbcIdempotencyKeys(app), Clock.systemUTC(), 1, 1);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String actor) { return new TenantContext(tenant, Set.of("*"), actor, Set.of(role), false); }
    private static TariffInput input(String code, long price) { return new TariffInput(Category.CONSULTATION, code, "Consultation " + code, price, 0, price, "7061", "Revenue", false); }
    private static void forbidden(Runnable r, Kind k) { assertThatThrownBy(r::run).isInstanceOfSatisfying(RevenueException.class, e -> assertThat(e.kind()).isEqualTo(k)); }
    private static ChargeRequest charge(String code) { return new ChargeRequest("p-1", ChargeKind.SERVICE, List.of(code), "Consultation", 1, "src-" + (++n)); }

    @Test
    void aTariffNeedsASecondPersonAndOnlyApprovedTariffsPriceACharge() {
        var maker = ctx("ten_a1", "admin", "maker");
        var checker = ctx("ten_a1", "admin", "checker");
        var c = svc.proposeTariff(maker, input("CODE-1", 4000), "k1");
        assertThat(c.status()).isEqualTo("draft");
        assertThat(svc.proposeTariff(maker, input("CODE-1", 4000), "k1").id()).isEqualTo(c.id());                    // idempotent replay
        // a draft prices nothing: the charge is posted UNPRICED, no number is guessed
        var unpriced = charges.post(maker, charge("CODE-1"));
        assertThat(unpriced.unpriced()).isTrue();
        assertThat(unpriced.unitPrice()).isZero();
        // the proposer cannot approve or reject it, at the service and at the database
        forbidden(() -> svc.approve(maker, c.id(), null), Kind.SEPARATION_OF_DUTIES);
        forbidden(() -> svc.reject(maker, c.id(), "no"), Kind.SEPARATION_OF_DUTIES);
        assertThatThrownBy(() -> inTenant("ten_a1", "update revenue_cycle.tariff_change set status = 'approved', checker = maker, decided_at = now() where id = '" + c.id() + "'", true))
                .hasMessageContaining("maker-checker");
        // another person approves: the tariff now exists with the approval reference and prices the next charge
        var approved = svc.approve(checker, c.id(), "ok");
        assertThat(approved.status()).isEqualTo("approved");
        var tariff = svc.getTariff(checker, approved.appliedRef());
        assertThat(tariff.approvalId()).isEqualTo(c.id());
        assertThat(tariff.standardPriceXaf()).isEqualTo(4000);
        var priced = charges.post(maker, charge("CODE-1"));
        assertThat(priced.unpriced()).isFalse();
        assertThat(priced.unitPrice()).isEqualTo(4000);
        // a decided change is final
        forbidden(() -> svc.approve(checker, c.id(), null), Kind.VERSION_CONFLICT);
        forbidden(() -> svc.reject(checker, c.id(), "late"), Kind.VERSION_CONFLICT);
    }

    @Test
    void rejectedAndStaleProposalsChangeNothingAndRetiredTariffsPriceNothing() {
        var maker = ctx("ten_a2", "admin", "maker");
        var checker = ctx("ten_a2", "admin", "checker");
        var created = svc.approve(checker, svc.proposeTariff(maker, input("CODE-2", 1000), null).id(), null);
        String id = created.appliedRef();
        forbidden(() -> svc.reject(checker, svc.proposeUpdate(maker, id, new TariffUpdate(1, null, 9999L, null, null, null, null, null)).id(), " "), Kind.INVALID);   // a reason is required
        var rejectMe = svc.proposeUpdate(maker, id, new TariffUpdate(1, null, 9999L, null, null, null, null, null));
        assertThat(svc.reject(checker, rejectMe.id(), "wrong price").status()).isEqualTo("rejected");
        assertThat(svc.getTariff(checker, id).standardPriceXaf()).isEqualTo(1000);                                   // a rejection changes nothing
        // two drafts against the same version: the second approval is stale
        var a = svc.proposeUpdate(maker, id, new TariffUpdate(1, null, 1100L, null, null, null, null, null));
        var b = svc.proposeUpdate(maker, id, new TariffUpdate(1, null, 1200L, null, null, null, null, null));
        svc.approve(checker, a.id(), null);
        forbidden(() -> svc.approve(checker, b.id(), null), Kind.VERSION_CONFLICT);
        assertThat(svc.getTariff(checker, id).standardPriceXaf()).isEqualTo(1100);
        assertThat(svc.entries(checker, null, null, 50).items()).hasSize(1);                                          // only the approved price change was journalled
        // retire: needs a reason and a second person; afterwards the tariff prices nothing
        forbidden(() -> svc.proposeRetire(maker, id, " "), Kind.INVALID);
        var retire = svc.proposeRetire(maker, id, "service withdrawn");
        assertThat(charges.post(maker, charge("CODE-2")).unpriced()).isFalse();                                       // still priced until approved
        svc.approve(checker, retire.id(), null);
        assertThat(svc.getTariff(checker, id).retiredAt()).isNotNull();
        assertThat(charges.post(maker, charge("CODE-2")).unpriced()).isTrue();
        // the writer role is admin only
        forbidden(() -> svc.proposeTariff(ctx("ten_a2", "clinician", "doc"), input("X", 1), null), Kind.FORBIDDEN);
    }

    @Test
    void everyFinalisedInvoiceCarriesAnImmutablePricingSnapshot() {
        var maker = ctx("ten_a3", "admin", "maker");
        var checker = ctx("ten_a3", "admin", "checker");
        String tariffId = svc.approve(checker, svc.proposeTariff(maker, input("CODE-3", 2500), null).id(), null).appliedRef();
        String approvalId = svc.getTariff(checker, tariffId).approvalId();
        owner.update("insert into revenue_cycle.pricing_settings (tenant_id, currency_code, currency_symbol, currency_decimals, tax_label, default_tax_rate_bp, updated_at, updated_by) values ('ten_a3','XAF','FCFA',0,'VAT',1925,now(),'t')");
        var posted = charges.post(maker, charge("CODE-3"));
        // still open: no snapshot yet, and it cannot be written by hand
        assertThat(snapshot("ten_a3", posted.invoiceId())).isNull();
        assertThatThrownBy(() -> inTenant("ten_a3", "update revenue_cycle.invoice set pricing_snapshot = '{\"x\":1}'::jsonb where id = '" + posted.invoiceId() + "'", true)).hasMessageContaining("written when the invoice is finalised");
        // paying it in full finalises it: the database writes the snapshot
        billing.recordPayment(ctx("ten_a3", "cashier", "cash"), new BillingService.PaymentInput(posted.invoiceId(), 2500, Method.CASH, null, null), null);
        JsonNode snap = snapshot("ten_a3", posted.invoiceId());
        assertThat(snap).isNotNull();
        assertThat(snap.at("/lines/0/unitPriceXaf").asLong()).isEqualTo(2500);
        assertThat(snap.at("/lines/0/priceSource").asString()).isEqualTo("TARIFF");
        assertThat(snap.at("/lines/0/tariffApprovalId").asString()).isEqualTo(approvalId);
        assertThat(snap.at("/approvalRefs/0").asString()).isEqualTo(approvalId);
        assertThat(snap.at("/currency/code").asString()).isEqualTo("XAF");
        assertThat(snap.at("/tax/defaultRateBp").asInt()).isEqualTo(1925);
        assertThat(snap.at("/totals/totalXaf").asLong()).isEqualTo(2500);
        // later configuration changes cannot rewrite history: new price, new tax rate, new currency settings
        svc.approve(checker, svc.proposeUpdate(maker, tariffId, new TariffUpdate(1, null, 9000L, null, null, null, null, null)).id(), null);
        owner.update("update revenue_cycle.pricing_settings set default_tax_rate_bp = 500, currency_code = 'EUR' where tenant_id = 'ten_a3'");
        assertThat(snapshot("ten_a3", posted.invoiceId())).isEqualTo(snap);
        // the database itself refuses to alter a finalised invoice's snapshot or amounts, even for the application role in its own tenant
        for (String sql : new String[] {"update revenue_cycle.invoice set pricing_snapshot = '{}'::jsonb where id = '" + posted.invoiceId() + "'",
                "update revenue_cycle.invoice set pricing_snapshot = null where id = '" + posted.invoiceId() + "'",
                "update revenue_cycle.invoice set snapshot_at = now() where id = '" + posted.invoiceId() + "'",
                "update revenue_cycle.invoice set total_amount = 1, subtotal = 1, balance_due = 0 where id = '" + posted.invoiceId() + "'",
                "update revenue_cycle.invoice set status = 'unpaid' where id = '" + posted.invoiceId() + "'",
                "delete from revenue_cycle.invoice where id = '" + posted.invoiceId() + "'"}) {
            assertThatThrownBy(() -> inTenant("ten_a3", sql, true)).as(sql).isInstanceOf(org.springframework.dao.DataAccessException.class);
        }
        assertThat(snapshot("ten_a3", posted.invoiceId())).isEqualTo(snap);
        // an unpriced line is recorded as such; an invoice with a caller-supplied line is snapshotted as SUPPLIED
        var line = new Line("Manual item", 2, 700, com.opeshealth.revenue_cycle.domain.Billing.Category.CONSULTATION, false, null, null);
        var inv = billing.createInvoice(maker, new BillingService.InvoiceInput("p-1", LocalDate.now().plusDays(7), Status.UNPAID, List.of(line), 0, 0, null), null);
        billing.recordPayment(ctx("ten_a3", "cashier", "cash"), new BillingService.PaymentInput(inv.id(), 1400, Method.CASH, null, null), null);
        JsonNode s2 = snapshot("ten_a3", inv.id());
        assertThat(s2.at("/lines/0/priceSource").asString()).isEqualTo("SUPPLIED");
        assertThat(s2.at("/unapprovedTariffLines").asInt()).isZero();
    }

    private static JsonNode snapshot(String tenant, String invoiceId) {
        String s = owner.queryForObject("select pricing_snapshot::text from revenue_cycle.invoice where tenant_id = ? and id = ?", String.class, tenant, invoiceId);
        return s == null ? null : JSON.readTree(s);
    }

    /** Runs one statement as the application role bound to a tenant (so RLS lets it see the rows and only the trigger or guard can refuse it). */
    private static void inTenant(String tenant, String sql, boolean expectChange) {
        app.execute((java.sql.Connection c) -> {
            c.setAutoCommit(false);
            try (var st = c.createStatement()) {
                st.execute("select set_config('app.tenant_id', '" + tenant + "', true)");
                st.execute(sql);
                c.commit();
            } catch (java.sql.SQLException e) {
                c.rollback();
                throw new org.springframework.jdbc.UncategorizedSQLException("inTenant", sql, e);
            }
            return null;
        });
    }
}
