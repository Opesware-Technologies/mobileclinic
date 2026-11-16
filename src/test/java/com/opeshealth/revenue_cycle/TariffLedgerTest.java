package com.opeshealth.revenue_cycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.api.JournalEntriesController;
import com.opeshealth.revenue_cycle.api.RevenueProblemAdvice;
import com.opeshealth.revenue_cycle.api.TariffPricesController;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.application.TariffLedgerService;
import com.opeshealth.revenue_cycle.application.TariffLedgerService.EntryInput;
import com.opeshealth.revenue_cycle.application.TariffLedgerService.TariffInput;
import com.opeshealth.revenue_cycle.application.TariffLedgerService.TariffUpdate;
import com.opeshealth.revenue_cycle.domain.Tariffs;
import com.opeshealth.revenue_cycle.domain.Tariffs.*;
import com.opeshealth.revenue_cycle.infrastructure.JdbcTariffRepository;
import com.opeshealth.revenue_cycle.infrastructure.OutboxRevenueEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Tariff price list and append-only journal on real PostgreSQL as the NOBYPASSRLS app role: rules, atomic price-change journalling, RLS read+write, append-only ledger, HTTP and flag gate. */
class TariffLedgerTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static TariffLedgerService svc;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String B = "/api/v1/revenue-cycle";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(TariffLedgerTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE tl_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_t1','T1'),('ten_t2','T2'),('ten_t3','T3'),('ten_t4','T4'),('ten_t5','T5'),('ten_t6','T6'),('ten_toff','Off'),('ten_thttp','Http')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_thttp','api.revenue_cycle',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("tl_login", "postgres"), "tl_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new TariffLedgerService(tx, new JdbcTariffRepository(app), new OutboxRevenueEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
        var flags = new JdbcTenantFeatureFlags(tx, app);
        mvc = MockMvcBuilders.standaloneSetup(new TariffPricesController(svc, flags), new com.opeshealth.revenue_cycle.api.TariffChangesController(svc, flags), new JournalEntriesController(svc, flags)).setControllerAdvice(new RevenueProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String actor) { return new TenantContext(tenant, Set.of("*"), actor, Set.of(role), false); }
    private static TenantContext admin(String tenant) { return ctx(tenant, "admin", "u-fin"); }

    private static TariffInput tariff(String code, long price) {
        return new TariffInput(Category.CONSULTATION, code, "General Consultation", price, 80, 500, "7061", "Revenue: General Outpatient Consultations", true);
    }

    private static EntryInput entry(long amount) {
        return new EntryInput(TransactionType.PATIENT_BILLING, "411000", "Accounts Receivable", "706100", "Revenue: Consultations", amount, "INV-1", "Billed consultation");
    }

    private static void problem(Kind kind, Runnable r) {
        assertThatThrownBy(r::run).isInstanceOfSatisfying(RevenueException.class, e -> assertThat(e.kind()).isEqualTo(kind));
    }

    @Test
    void priceChangeAndItsJournalEntryAreOneTransactionAttributedToTheActor() {
        TenantContext a = admin("ten_t1");
        TariffPrice t = svc.createTariff(a, tariff("TAR-CONS-GEN-01", 2500), "k-create");
        assertThat(t.version()).isEqualTo(1);
        assertThat(svc.entries(a, null, null, 50).items()).isEmpty();                                     // creating a tariff is not a price adjustment

        TariffPrice up = svc.updateTariff(a, t.id(), new TariffUpdate(1, null, 3000L, null, null, null, null, null));
        assertThat(up.standardPriceXaf()).isEqualTo(3000);
        assertThat(up.version()).isEqualTo(2);
        assertThat(up.lastModifiedByActor()).isEqualTo("u-fin");
        var entries = svc.entries(a, TransactionType.TARIFF_ADJUSTMENT, null, 50).items();
        assertThat(entries).hasSize(1);
        JournalEntry e = entries.get(0);
        assertThat(e.amountXaf()).isEqualTo(500);
        assertThat(e.debitCode()).isEqualTo("7061");
        assertThat(e.creditCode()).isEqualTo("311000");
        assertThat(e.referenceId()).isEqualTo("TAR-CONS-GEN-01");
        assertThat(e.recordedByActor()).isEqualTo("u-fin");                                              // not an invented 'Financial Administrator'
        assertThat(e.description()).contains("2500 -> 3000");
        var z = Instant.now().atZone(ZoneOffset.UTC);
        assertThat(e.voucherNumber()).isEqualTo(String.format("JRN-%d-%02d-001", z.getYear(), z.getMonthValue()));

        // a decrease is journalled with the absolute difference (TypeScript behaviour), and the next voucher is 002
        svc.updateTariff(a, t.id(), new TariffUpdate(2, null, 2800L, null, null, null, null, null));
        var all = svc.entries(a, null, null, 50).items();
        assertThat(all).hasSize(2);
        assertThat(all.get(0).amountXaf()).isEqualTo(200);
        assertThat(all.get(0).voucherNumber()).endsWith("-002");

        // a non-price edit journals nothing
        svc.updateTariff(a, t.id(), new TariffUpdate(3, "Renamed", null, 70, null, null, null, null));
        assertThat(svc.entries(a, null, null, 50).items()).hasSize(2);
        assertThat(svc.getTariff(a, t.id()).name()).isEqualTo("Renamed");
    }

    @Test
    void staleVersionDuplicateCodeAndInvalidValuesAreRejected() {
        TenantContext a = admin("ten_t6");
        TariffPrice t = svc.createTariff(a, tariff("TAR-DUP-1", 1000), "k-dup");
        problem(Kind.INVALID, () -> svc.createTariff(a, tariff("TAR-DUP-1", 1200), "k-dup2"));           // unique per tenant
        problem(Kind.VERSION_CONFLICT, () -> svc.updateTariff(a, t.id(), new TariffUpdate(9, null, 1100L, null, null, null, null, null)));
        problem(Kind.INVALID, () -> svc.updateTariff(a, t.id(), new TariffUpdate(1, null, -5L, null, null, null, null, null)));   // TypeScript accepted negative prices
        problem(Kind.INVALID, () -> svc.updateTariff(a, t.id(), new TariffUpdate(1, null, null, 101, null, null, null, null)));
        problem(Kind.INVALID, () -> svc.createTariff(a, new TariffInput(null, "X", "n", 1, 1, 1, "7", "n", false), "k-x"));
        problem(Kind.INVALID, () -> svc.createTariff(a, tariff(" ", 1), "k-y"));
        problem(Kind.NOT_FOUND, () -> svc.updateTariff(a, "nope", new TariffUpdate(1, null, 1L, null, null, null, null, null)));
        assertThat(svc.getTariff(a, t.id()).standardPriceXaf()).isEqualTo(1000);                          // failed edits changed nothing
    }

    @Test
    void createsAreIdempotentAndKeyReuseWithDifferentBodyConflicts() {
        TenantContext a = admin("ten_t5");
        TariffPrice one = svc.createTariff(a, tariff("TAR-IDEM-1", 700), "k-idem");
        TariffPrice two = svc.createTariff(a, tariff("TAR-IDEM-1", 700), "k-idem");
        assertThat(two.id()).isEqualTo(one.id());
        problem(Kind.IDEMPOTENCY_CONFLICT, () -> svc.createTariff(a, tariff("TAR-IDEM-2", 700), "k-idem"));
        JournalEntry e1 = svc.record(a, entry(100), "k-j");
        assertThat(svc.record(a, entry(100), "k-j").id()).isEqualTo(e1.id());
        problem(Kind.IDEMPOTENCY_CONFLICT, () -> svc.record(a, entry(101), "k-j"));
    }

    @Test
    void journalRulesAndRoles() {
        TenantContext a = admin("ten_t4");
        svc.createTariff(a, tariff("TAR-J-1", 10), "k-j1");
        problem(Kind.INVALID, () -> svc.record(a, entry(0), "j0"));
        problem(Kind.INVALID, () -> svc.record(a, new EntryInput(TransactionType.CNPS_SUBSIDY, "411000", "AR", "411000", "AR", 5, "R", "same account"), "j1"));
        problem(Kind.INVALID, () -> svc.record(a, new EntryInput(TransactionType.CNPS_SUBSIDY, "411000", "AR", "706100", "Rev", 5, " ", "no reference"), "j2"));
        TenantContext clinician = ctx("ten_t4", "clinician", "u-doc");
        assertThat(svc.tariffs(clinician, null, null, 10).items()).isNotEmpty();                          // clinicians read prices
        problem(Kind.FORBIDDEN, () -> svc.entries(clinician, null, null, 10));                              // but not the ledger
        problem(Kind.FORBIDDEN, () -> svc.createTariff(clinician, tariff("TAR-NOPE", 1), "k"));
        problem(Kind.FORBIDDEN, () -> svc.record(clinician, entry(5), "k"));
        problem(Kind.FORBIDDEN, () -> svc.tariffs(ctx("ten_t4", "nurse", "u-n"), null, null, 10));
    }

    @Test
    void tenantIsolationReadAndWriteAndAppendOnly() {
        TenantContext a = admin("ten_t2");
        TenantContext b = admin("ten_t3");
        TariffPrice t = svc.createTariff(a, tariff("TAR-ISO-1", 900), "k-iso");
        JournalEntry e = svc.record(a, entry(50), "k-iso-j");
        // read isolation
        assertThat(svc.tariffs(b, null, null, 50).items()).isEmpty();
        assertThat(svc.entries(b, null, null, 50).items()).isEmpty();
        problem(Kind.NOT_FOUND, () -> svc.getTariff(b, t.id()));
        problem(Kind.NOT_FOUND, () -> svc.getEntry(b, e.id()));
        problem(Kind.NOT_FOUND, () -> svc.updateTariff(b, t.id(), new TariffUpdate(1, null, 1L, null, null, null, null, null)));
        // write isolation: the same code is free in another tenant, and a forged tenant_id is rejected by RLS WITH CHECK
        assertThat(svc.createTariff(b, tariff("TAR-ISO-1", 900), "k-iso-b").id()).isNotEqualTo(t.id());
        assertThatThrownBy(() -> tx.execute(b, () -> app.update("insert into revenue_cycle.accounting_journal_entry (tenant_id, id, entry_date, voucher_number, transaction_type, account_debit_code, account_debit_name, account_credit_code, account_credit_name, amount_xaf, reference_id, description, recorded_by_actor) values ('ten_t2','forged',now(),'JRN-X','patient_billing','1','a','2','b',1,'r','d','x')")))
                .isInstanceOf(Exception.class);
        // append-only ledger: no update, no delete, even for the owning tenant
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update revenue_cycle.accounting_journal_entry set amount_xaf = 1"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from revenue_cycle.accounting_journal_entry"))).isInstanceOf(Exception.class);
        assertThat(svc.getEntry(a, e.id()).amountXaf()).isEqualTo(50);
    }

    @Test
    void databaseConstraintsHoldBelowTheServiceLayer() {
        TenantContext a = admin("ten_t2");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into revenue_cycle.tariff_price (tenant_id, id, category, minsante_tariff_code, name, standard_price_xaf, cnps_co_pay_pct, subsidized_price_xaf, ledger_account_code, ledger_account_name, is_tax_exempt, last_modified_at, last_modified_by_actor) values ('ten_t2','bad','consultation','C','n',-1,10,0,'7','n',false,now(),'x')")))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into revenue_cycle.tariff_price (tenant_id, id, category, minsante_tariff_code, name, standard_price_xaf, cnps_co_pay_pct, subsidized_price_xaf, ledger_account_code, ledger_account_name, is_tax_exempt, last_modified_at, last_modified_by_actor) values ('ten_t2','bad2','magic','C2','n',1,10,0,'7','n',false,now(),'x')")))
                .isInstanceOf(Exception.class);
    }

    @Test
    void priceChangeJournalEntryMatchesTheTypeScriptShape() {
        var before = new TariffPrice("t", Category.LABORATORY, "TAR-LAB-RDT-01", "Malaria RDT", 1500, 90, 150, "7063", "Revenue: Rapid Diagnostic Laboratory", true, Instant.EPOCH, "x", 1);
        var after = before.with(1200L, null, null, null, null, null, null, Instant.EPOCH, "x");
        JournalEntry e = Tariffs.priceChange("e", Instant.EPOCH, "JRN-2026-11-001", before, after, "u1");
        assertThat(e.type()).isEqualTo(TransactionType.TARIFF_ADJUSTMENT);
        assertThat(e.debitCode()).isEqualTo("7063");
        assertThat(e.debitName()).isEqualTo("Revenue: Rapid Diagnostic Laboratory");
        assertThat(e.creditCode()).isEqualTo("311000");
        assertThat(e.creditName()).isEqualTo("Operating Tariff Variance");
        assertThat(e.amountXaf()).isEqualTo(300);
        assertThat(e.description()).isEqualTo("Tariff update for Malaria RDT (1500 -> 1200 XAF)");
    }

    // ---- HTTP ------------------------------------------------------------------------------------------------------------
    private static void as(String tenant, String role) { TenantContextHolder.set(ctx(tenant, role, "u-" + role)); }
    private static void as(String tenant, String role, String actor) { TenantContextHolder.set(ctx(tenant, role, actor)); }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    @Test
    void httpLifecycleFlagGateAndProblems() throws Exception {
        String json = "{\"category\":\"laboratory\",\"minsanteTariffCode\":\"TAR-H-1\",\"name\":\"Rapid test\",\"standardPriceXaf\":1500,\"cnpsCoPayPercentage\":90,\"subsidizedPriceXaf\":150,\"ledgerAccountCode\":\"7063\",\"ledgerAccountName\":\"Lab revenue\",\"isTaxExempt\":true}";
        as("ten_toff", "admin");
        mvc.perform(get(B + "/tariff-prices")).andExpect(status().isNotFound());                            // flag off
        mvc.perform(get(B + "/journal-entries")).andExpect(status().isNotFound());
        as("ten_thttp", "admin");
        send(B + "/tariff-prices", json, null).andExpect(status().isBadRequest());                          // Idempotency-Key required
        send(B + "/tariff-prices", json.replace("laboratory", "magic"), "h0").andExpect(status().isBadRequest());
        JsonNode ch = body(send(B + "/tariff-prices", json, "h1").andExpect(status().isAccepted()));                  // D1080: a proposal, not a price
        assertThat(ch.get("status").asString()).isEqualTo("draft");
        mvc.perform(get(B + "/tariff-prices").param("category", "laboratory")).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        as("ten_thttp", "admin", "u-checker");
        JsonNode t0 = body(mvc.perform(post(B + "/tariff-changes/" + ch.get("id").asString() + "/approve").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk()));
        assertThat(t0.get("status").asString()).isEqualTo("approved");
        String id = t0.get("appliedTariffId").asString();
        JsonNode t = body(mvc.perform(get(B + "/tariff-prices/" + id)).andExpect(status().isOk()));
        assertThat(t.get("standardPriceXaf").asLong()).isEqualTo(1500);
        assertThat(t.get("approvalId").asString()).isEqualTo(ch.get("id").asString());
        as("ten_thttp", "admin");
        JsonNode upCh = body(mvc.perform(put(B + "/tariff-prices/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"version\":1,\"standardPriceXaf\":1800}")).andExpect(status().isAccepted()));
        as("ten_thttp", "admin", "u-checker");
        mvc.perform(post(B + "/tariff-changes/" + upCh.get("id").asString() + "/approve").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
        JsonNode up = body(mvc.perform(get(B + "/tariff-prices/" + id)).andExpect(status().isOk()));
        assertThat(up.get("standardPriceXaf").asLong()).isEqualTo(1800);
        assertThat(up.get("version").asLong()).isEqualTo(2);
        as("ten_thttp", "admin");
        mvc.perform(put(B + "/tariff-prices/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"version\":1,\"standardPriceXaf\":1900}")).andExpect(status().isConflict());
        JsonNode list = body(mvc.perform(get(B + "/journal-entries").param("transactionType", "tariff_adjustment")).andExpect(status().isOk()));
        assertThat(list.get("items")).hasSize(1);
        assertThat(list.get("items").get(0).get("amountXaf").asLong()).isEqualTo(300);
        mvc.perform(get(B + "/journal-entries").param("transactionType", "bogus")).andExpect(status().isBadRequest());
        mvc.perform(get(B + "/tariff-prices").param("category", "laboratory")).andExpect(status().isOk());
        mvc.perform(get(B + "/tariff-prices/nope")).andExpect(status().isNotFound());
        as("ten_thttp", "clinician");
        mvc.perform(get(B + "/journal-entries")).andExpect(status().isForbidden());
        send(B + "/journal-entries", "{\"transactionType\":\"patient_billing\",\"accountDebitCode\":\"1\",\"accountDebitName\":\"a\",\"accountCreditCode\":\"2\",\"accountCreditName\":\"b\",\"amountXaf\":5,\"referenceId\":\"r\",\"description\":\"d\"}", "h2").andExpect(status().isForbidden());
    }
}
