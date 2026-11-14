package com.opeshealth.revenue_cycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.revenue_cycle.api.RevenueProblemAdvice;
import com.opeshealth.revenue_cycle.api.TariffLedgerMigrationController;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.application.TariffLedgerMigrationService;
import com.opeshealth.revenue_cycle.application.TariffLedgerMigrationService.LegacyExport;
import com.opeshealth.revenue_cycle.application.TariffLedgerMigrationService.LegacyJournalEntry;
import com.opeshealth.revenue_cycle.application.TariffLedgerMigrationService.LegacyTariff;
import com.opeshealth.revenue_cycle.application.TariffLedgerService;
import com.opeshealth.revenue_cycle.application.TariffLedgerService.EntryInput;
import com.opeshealth.revenue_cycle.application.TariffLedgerService.TariffUpdate;
import com.opeshealth.revenue_cycle.domain.Tariffs.JournalEntry;
import com.opeshealth.revenue_cycle.domain.Tariffs.TransactionType;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Legacy tariff price list + accounting journal importer (D166, D167) on real PostgreSQL as the NOBYPASSRLS app role: counts and reasons, dry run == real run,
 * idempotent re-run, checksum reconciliation, voucher counter raised past imported numbers, append-only journal, RLS read and write isolation, role/facility
 * scope, audit row, REST flag gate. Synthetic fixtures only.
 */
class TariffLedgerMigrationTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static TariffLedgerMigrationService mig;
    private static TariffLedgerService ledger;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** Fixed clock in the same month as the imported vouchers, so the service's next voucher draws from the counter the import raised. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2031-11-20T10:00:00Z"), ZoneOffset.UTC);

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(TariffLedgerMigrationTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE tlm_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_m1','M1'),('ten_m2','M2'),('ten_m3','M3'),('ten_m4','M4'),('ten_mhttp','Http'),('ten_moff','Off')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_mhttp','api.revenue_cycle',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("tlm_login", "postgres"), "tlm_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var repo = new JdbcTariffRepository(app);
        var events = new OutboxRevenueEvents(app);
        mig = new TariffLedgerMigrationService(tx, repo, events, new JdbcMigrationRuns(app), CLOCK);
        ledger = new TariffLedgerService(tx, repo, events, new JdbcIdempotencyKeys(app), CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new TariffLedgerMigrationController(mig, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new RevenueProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext admin(String tenant, String... fac) { return new TenantContext(tenant, Set.of(fac.length == 0 ? new String[] {"*"} : fac), "mig-admin", Set.of("admin"), false); }

    private static long count(String tenant, String sql) { return tx.execute(admin(tenant), () -> app.queryForObject(sql, Long.class)); }

    private static LegacyTariff tar(String id, String code, double price) {
        return new LegacyTariff(id, "consultation", code, "Synthetic consult " + id, price, 80.0, 500.0, "7061", "Revenue: Synthetic", true, "2031-11-10T08:00:00Z");
    }

    private static LegacyJournalEntry jrn(String id, String voucher, String type, String dr, String cr, Double amount, String desc, String date) {
        return new LegacyJournalEntry(id, date, voucher, type, dr, "Debit " + dr, cr, "Credit " + cr, amount, "REF-" + id, desc, "Synthetic Clerk");
    }

    private static LegacyJournalEntry jrn(String id, String voucher, double amount) {
        return jrn(id, voucher, "patient_billing", "411000", "706100", amount, "Synthetic billing " + id, "2031-11-11T08:30:00Z");
    }

    private static LegacyExport fixture() {
        List<LegacyTariff> t = List.of(
                tar("tar-01", "SYN-CONS-01", 2500),
                tar("tar-02", "SYN-CONS-02", 5000),
                tar("tar-03", "SYN-CONS-01", 3000),                                                                  // duplicate tariff code
                new LegacyTariff("tar-04", "massage", "SYN-X-04", "Bad category", 100.0, 0.0, 100.0, "7061", "R", false, null),       // bad enum
                new LegacyTariff("tar-05", "laboratory", "SYN-LAB-05", "Frac", 1500.5, 0.0, 1500.0, "7063", "R", true, null),         // fractional XAF
                new LegacyTariff("tar-06", "laboratory", "SYN-LAB-06", "Copay", 1500.0, 120.0, 0.0, "7063", "R", true, null),         // co-pay > 100
                new LegacyTariff("tar-07", "laboratory", "SYN-LAB-07", "Neg", -1.0, 0.0, 0.0, "7063", "R", true, null),               // negative
                new LegacyTariff("tar-08", "laboratory", "SYN-LAB-08", "Date", 10.0, 0.0, 0.0, "7063", "R", true, "yesterday"),        // bad date
                new LegacyTariff("tar-09", "procedure", "SYN-PRC-09", "Blank acct", 10.0, 0.0, 0.0, " ", "R", true, null),            // blank ledger account
                tar("tar-01", "SYN-CONS-01", 2500));                                                                 // repeated in the file: skipped
        List<LegacyJournalEntry> j = List.of(
                jrn("gl-001", "JRN-2031-11-001", 2500),
                jrn("gl-002", "JRN-2031-11-007", 9000),
                jrn("gl-003", "JRN-2031-10-042", 1350),
                jrn("gl-004", "JRN-2031-11-008", "tariff_adjustment", "7061", "311000", 2500.0, "Tariff update for Synthetic consult (2,500 -> 5,000 XAF)", "2031-11-12T08:00:00Z"),
                jrn("gl-005", "JRN-2031-11-009", "tariff_adjustment", "7061", "311000", 2400.0, "Tariff update for Synthetic consult (2 500 -> 5 000 XAF)", "2031-11-12T09:00:00Z"),   // amount != |new - old|: mismatched totals
                jrn("gl-006", "JRN-2031-11-010", "patient_billing", "411000", "411000", 100.0, "Same account", "2031-11-12T09:00:00Z"),   // unbalanced: debit == credit
                jrn("gl-007", "JRN-2031-11-011", 99.5),                                                              // fractional XAF
                jrn("gl-008", "JRN-2031-11-001", 100),                                                               // duplicate voucher
                jrn("gl-009", "JRN-2031-11-012", "bribe", "411000", "706100", 100.0, "Bad enum", "2031-11-12T09:00:00Z"),        // bad enum
                jrn("gl-010", "JRN-2031-11-013", "patient_billing", "411000", "706100", 100.0, "Bad date", "11/12/2031"),        // bad date
                jrn("gl-011", "JRN-2031-11-014", "patient_billing", "411000", "706100", 100.0, "No date", null),                 // missing date
                jrn("gl-012", "JRN-2031-11-015", "patient_billing", "", "706100", 100.0, "No debit", "2031-11-12T09:00:00Z"),    // bad account
                jrn("gl-013", "JRN-2031-11-016", "patient_billing", "411000", "706100", -100.0, "Neg", "2031-11-12T09:00:00Z"),  // negative
                jrn("gl-014", "VCH-0001", 100),                                                                      // malformed voucher: never renumbered
                jrn("gl-015", "JRN-2031-11-017", "patient_billing", "411000", "706100", 0.0, "Zero", "2031-11-12T09:00:00Z"));  // zero
        return new LegacyExport(t, j);
    }

    private static List<String> reasons(Reconciliation.EntityReport e) { return e.rejections().stream().map(r -> r.id() + ": " + r.reason()).toList(); }

    @Test
    void importsValidatesReconcilesAndIsIdempotent() {
        String t = "ten_m1";
        Reconciliation.Report dry = mig.run(admin(t), "fac_m", fixture(), true);
        assertThat(count(t, "select count(*) from revenue_cycle.tariff_price")).isZero();
        assertThat(count(t, "select count(*) from revenue_cycle.accounting_journal_entry")).isZero();
        assertThat(count(t, "select count(*) from revenue_cycle.sequence_counter")).isZero();

        Reconciliation.Report real = mig.run(admin(t), "fac_m", fixture(), false);
        assertThat(real.reconciled()).isTrue();
        for (int i = 0; i < 2; i++) {
            var d = dry.entities().get(i); var r = real.entities().get(i);
            assertThat(List.of(d.source(), d.imported(), d.skippedExisting(), d.rejected())).isEqualTo(List.of(r.source(), r.imported(), r.skippedExisting(), r.rejected()));
            assertThat(d.sourceChecksum()).isEqualTo(r.sourceChecksum());
            assertThat(r.source()).isEqualTo(r.imported() + r.skippedExisting() + r.rejected());
            assertThat(r.checksumMatch()).isTrue();
        }
        var tars = real.entities().get(0);
        assertThat(List.of(tars.source(), tars.imported(), tars.skippedExisting(), tars.rejected())).isEqualTo(List.of(10, 2, 1, 7));
        assertThat(reasons(tars)).anySatisfy(s -> assertThat(s).contains("tar-03", "tariff code already used"))
                .anySatisfy(s -> assertThat(s).contains("tar-04", "unknown category"))
                .anySatisfy(s -> assertThat(s).contains("tar-05", "whole number"))
                .anySatisfy(s -> assertThat(s).contains("tar-06", "between 0 and 100"))
                .anySatisfy(s -> assertThat(s).contains("tar-07", "negative"))
                .anySatisfy(s -> assertThat(s).contains("tar-08", "invalid lastModifiedAt"))
                .anySatisfy(s -> assertThat(s).contains("tar-09", "ledgerAccountCode is required"));
        var jn = real.entities().get(1);
        assertThat(List.of(jn.source(), jn.imported(), jn.skippedExisting(), jn.rejected())).isEqualTo(List.of(15, 4, 0, 11));
        assertThat(reasons(jn)).anySatisfy(s -> assertThat(s).contains("gl-005", "does not match the price change", "= 2500"))
                .anySatisfy(s -> assertThat(s).contains("gl-006", "not a double entry"))
                .anySatisfy(s -> assertThat(s).contains("gl-007", "whole number"))
                .anySatisfy(s -> assertThat(s).contains("gl-008", "voucher number already used"))
                .anySatisfy(s -> assertThat(s).contains("gl-009", "unknown transactionType"))
                .anySatisfy(s -> assertThat(s).contains("gl-010", "invalid entryDate"))
                .anySatisfy(s -> assertThat(s).contains("gl-011", "entryDate is required"))
                .anySatisfy(s -> assertThat(s).contains("gl-012", "accountDebitCode is required"))
                .anySatisfy(s -> assertThat(s).contains("gl-013", "negative"))
                .anySatisfy(s -> assertThat(s).contains("gl-014", "not JRN-YYYY-MM-NNN"))
                .anySatisfy(s -> assertThat(s).contains("gl-015", "positive"));

        // ported exactly: legacy voucher, date, accounts and amount kept; recorder marked as imported
        JournalEntry e = tx.execute(admin(t), () -> new JdbcTariffRepository(app).findEntry(t, "gl-004").orElseThrow());
        assertThat(e.voucherNumber()).isEqualTo("JRN-2031-11-008");
        assertThat(e.amountXaf()).isEqualTo(2500);
        assertThat(e.entryDate()).isEqualTo(Instant.parse("2031-11-12T08:00:00Z"));
        assertThat(e.recordedByActor()).isEqualTo("legacy-import:Synthetic Clerk");
        assertThat(count(t, "select count(*) from revenue_cycle.tariff_price where last_modified_by_actor = 'legacy-import' and subsidized_price_xaf = 500")).isEqualTo(2);

        // idempotent re-run: everything already present is skipped, nothing overwritten, still reconciled
        Reconciliation.Report again = mig.run(admin(t), "fac_m", fixture(), false);
        assertThat(again.reconciled()).isTrue();
        assertThat(again.entities().get(0).imported()).isZero();
        assertThat(again.entities().get(0).skippedExisting()).isEqualTo(3);
        assertThat(again.entities().get(1).imported()).isZero();
        assertThat(again.entities().get(1).skippedExisting()).isEqualTo(4);
        assertThat(count(t, "select count(*) from revenue_cycle.accounting_journal_entry")).isEqualTo(4);

        // audit: one row per run, dry runs included
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'revenue_cycle' and dry_run")).isEqualTo(1);
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'revenue_cycle' and not dry_run")).isEqualTo(2);
    }

    @Test
    void voucherCounterIsRaisedPastImportedNumbers() {
        String t = "ten_m2";
        ledger.record(admin(t), new EntryInput(TransactionType.PATIENT_BILLING, "411000", "AR", "706100", "Rev", 10, "REF-A", "before import"), null);   // JRN-2031-11-001
        var rep = mig.run(admin(t), "fac_m", new LegacyExport(List.of(tar("tar-x", "SYN-X", 1000)), List.of(
                jrn("gl-a", "JRN-2031-11-001", 100),       // collides with the voucher the service already issued
                jrn("gl-b", "JRN-2031-11-020", 200))), false);
        assertThat(reasons(rep.entities().get(1))).singleElement().satisfies(s -> assertThat(s).contains("gl-a", "voucher number already used"));
        JournalEntry next = ledger.record(admin(t), new EntryInput(TransactionType.PATIENT_BILLING, "411000", "AR", "706100", "Rev", 10, "REF-B", "after import"), null);
        assertThat(next.voucherNumber()).isEqualTo("JRN-2031-11-021");
        // a price change journalled by the service after the import also draws past the imported numbers
        var tariff = ledger.getTariff(admin(t), "tar-x");
        ledger.updateTariff(admin(t), "tar-x", new TariffUpdate(tariff.version(), null, 1200L, null, null, null, null, null));
        assertThat(count(t, "select count(*) from revenue_cycle.accounting_journal_entry where voucher_number = 'JRN-2031-11-022' and amount_xaf = 200 and transaction_type = 'tariff_adjustment'")).isEqualTo(1);
    }

    @Test
    void journalStaysAppendOnlyAndRlsIsolatesReadsAndWrites() {
        String t = "ten_m3";
        mig.run(admin(t), "fac_m", new LegacyExport(List.of(tar("tar-r", "SYN-R", 1000)), List.of(jrn("gl-r", "JRN-2031-11-005", 300))), false);
        assertThatThrownBy(() -> tx.execute(admin(t), () -> app.update("update revenue_cycle.accounting_journal_entry set amount_xaf = 1 where id = 'gl-r'"))).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> tx.execute(admin(t), () -> app.update("delete from revenue_cycle.accounting_journal_entry where id = 'gl-r'"))).rootCause().hasMessageContaining("permission denied");
        // read isolation: another tenant sees nothing, and its import of the same ids is independent
        assertThat(count("ten_m4", "select count(*) from revenue_cycle.accounting_journal_entry")).isZero();
        assertThat(count("ten_m4", "select count(*) from revenue_cycle.tariff_price")).isZero();
        var other = mig.run(admin("ten_m4"), "fac_m", new LegacyExport(List.of(tar("tar-r", "SYN-R", 1000)), List.of(jrn("gl-r", "JRN-2031-11-005", 300))), false);
        assertThat(other.entities().get(0).imported()).isEqualTo(1);
        assertThat(other.entities().get(1).imported()).isEqualTo(1);
        // write isolation: inserting a row for another tenant is refused by RLS
        assertThatThrownBy(() -> tx.execute(admin(t), () -> app.update("insert into revenue_cycle.accounting_journal_entry (tenant_id, id, entry_date, voucher_number, transaction_type, account_debit_code, account_debit_name, account_credit_code, account_credit_name, amount_xaf, reference_id, description, recorded_by_actor) values ('ten_m4','gl-z',now(),'JRN-2031-11-099','patient_billing','1','a','2','b',1,'r','d','x')")))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> tx.execute(admin(t), () -> app.update("insert into revenue_cycle.tariff_price (tenant_id, id, category, minsante_tariff_code, name, standard_price_xaf, cnps_co_pay_pct, subsidized_price_xaf, ledger_account_code, ledger_account_name, is_tax_exempt, last_modified_at, last_modified_by_actor) values ('ten_m4','tar-z','procedure','Z','z',1,0,1,'1','a',true,now(),'x')")))
                .rootCause().hasMessageContaining("row-level security");
        assertThat(count("ten_m4", "select count(*) from revenue_cycle.accounting_journal_entry")).isEqualTo(1);
    }

    @Test
    void adminOnlyFacilityScopedAndSizeCapped() {
        var export = new LegacyExport(List.of(tar("tar-f", "SYN-F", 10)), List.of());
        for (String role : List.of("clinician", "saas_admin", "nurse")) {
            assertThatThrownBy(() -> mig.run(new TenantContext("ten_m4", Set.of("*"), "u", Set.of(role), false), "fac_m", export, true))
                    .isInstanceOf(RevenueException.class).satisfies(x -> assertThat(((RevenueException) x).kind()).isEqualTo(Kind.FORBIDDEN));
        }
        assertThatThrownBy(() -> mig.run(admin("ten_m4", "fac_x"), "fac_m", export, true)).isInstanceOf(RevenueException.class).hasMessageContaining("facility");
        assertThatThrownBy(() -> mig.run(admin("ten_m4"), " ", export, true)).isInstanceOf(RevenueException.class).hasMessageContaining("facilityId");
        List<LegacyTariff> big = new ArrayList<>();
        for (int i = 0; i <= Reconciliation.MAX_RECORDS; i++) big.add(null);
        assertThatThrownBy(() -> mig.run(admin("ten_m4"), "fac_m", new LegacyExport(big, List.of()), true)).isInstanceOf(RevenueException.class).hasMessageContaining("at most");
    }

    private static MvcResult postAs(String tenant, String role, String body) throws Exception {
        TenantContextHolder.set(new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false));
        return mvc.perform(post("/api/v1/revenue-cycle/tariff-migrations").contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
    }

    @Test
    void restIsFlagGatedAdminOnlyAndSupportsDryRun() throws Exception {
        String body = "{\"facilityId\":\"fac_m\",\"dryRun\":true,\"data\":{\"tariffPrices\":[{\"id\":\"tar-h\",\"category\":\"pharmacy\",\"minsanteTariffCode\":\"SYN-H\",\"name\":\"H\",\"standardPriceXaf\":100,"
                + "\"cnpsCoPayPercentage\":0,\"subsidizedPriceXaf\":100,\"ledgerAccountCode\":\"7071\",\"ledgerAccountName\":\"Pharmacy\",\"isTaxExempt\":false,\"lastModifiedAt\":\"2031-11-10T08:00:00Z\"}],"
                + "\"accountingJournal\":[{\"id\":\"gl-h\",\"entryDate\":\"2031-11-11T08:30:00Z\",\"voucherNumber\":\"JRN-2031-11-001\",\"transactionType\":\"momo_collection\",\"accountDebitCode\":\"512002\","
                + "\"accountDebitName\":\"MoMo\",\"accountCreditCode\":\"411000\",\"accountCreditName\":\"AR\",\"amountXaf\":2500,\"referenceId\":\"PAY-X\",\"description\":\"Synthetic\",\"recordedBy\":\"Gateway\"}],\"invoices\":[]}}";
        MvcResult ok = postAs("ten_mhttp", "admin", body);
        assertThat(ok.getResponse().getStatus()).isEqualTo(200);
        JsonNode rep = JSON.readTree(ok.getResponse().getContentAsString());
        assertThat(rep.get("dryRun").asBoolean()).isTrue();
        assertThat(rep.get("reconciled").asBoolean()).isTrue();
        assertThat(rep.get("entities").get(0).get("imported").asInt()).isEqualTo(1);
        assertThat(rep.get("entities").get(1).get("imported").asInt()).isEqualTo(1);
        assertThat(count("ten_mhttp", "select count(*) from revenue_cycle.accounting_journal_entry")).isZero();
        assertThat(count("ten_mhttp", "select count(*) from platform.migration_run where dry_run")).isEqualTo(1);
        assertThat(postAs("ten_mhttp", "clinician", body).getResponse().getStatus()).isEqualTo(403);
        assertThat(postAs("ten_moff", "admin", body).getResponse().getStatus()).isEqualTo(404);
    }
}
