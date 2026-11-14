package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcMigrationRuns;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.research_ctms.api.ResearchMigrationController;
import com.opeshealth.research_ctms.api.ResearchProblemAdvice;
import com.opeshealth.research_ctms.application.InKindCatalog;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchMigrationService;
import com.opeshealth.research_ctms.domain.Licensing;
import com.opeshealth.research_ctms.infrastructure.JdbcResearchRepository;
import com.opeshealth.research_ctms.infrastructure.OutboxResearchEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Legacy export -> typed research_ctms tables (licensing agreements + insert-only ledger, scrubbing log, de-identification pipelines) on real PostgreSQL as the
 * NOBYPASSRLS app role: counts, field-only rejection reasons (seal mismatch, missing salt, fractional XAF, bad vocabulary, bad date), dry run == real run, idempotent
 * re-runs, checksums, RLS read/write isolation, append-only ledger, roles, audit, HTTP. Synthetic fixtures only.
 */
class ResearchMigrationTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static ResearchMigrationService service;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    // distinctive synthetic values that must never surface in a reason, report, event or migration_run row
    private static final String SALT = "zzSaltSecretQX9";
    private static final String SCRUB_TEXT = "ZZSCRUBBEDTEXTQX";
    private static final String SIGNED = "2026-03-01T10:00:00.123Z";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ResearchMigrationTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rm_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_r' || g, 'R' || g FROM generate_series(1, 5) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_r1', 'api.research_ctms', true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rm_login", "postgres"), "rm_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        service = new ResearchMigrationService(tx, new JdbcResearchRepository(app), InKindCatalog.fromClasspath(), new OutboxResearchEvents(app), new JdbcMigrationRuns(app), Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new ResearchMigrationController(service, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new ResearchProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext admin(String tenant, String... fac) { return new TenantContext(tenant, Set.of(fac), "mig-admin", Set.of("admin"), false); }

    private static int count(String tenant, String sql, Object... args) { return tx.execute(admin(tenant, "*"), () -> app.queryForObject(sql, Integer.class, args)); }

    private static List<String> counts(Reconciliation.Report r) { return r.entities().stream().map(e -> e.entity() + ":" + e.source() + "/" + e.imported() + "/" + e.skippedExisting() + "/" + e.rejected()).toList(); }

    private static String reasons(Reconciliation.Report r, String entity) {
        return r.entities().stream().filter(e -> e.entity().equals(entity)).flatMap(e -> e.rejections().stream()).map(x -> x.id() + ": " + x.reason()).reduce("", (a, b) -> a + "\n" + b);
    }

    private static void sane(Reconciliation.Report r) {
        assertThat(r.reconciled()).isTrue();
        for (var e : r.entities()) {
            assertThat(e.checksumMatch()).isTrue();
            assertThat(e.source()).isEqualTo(e.imported() + e.skippedExisting() + e.rejected());
            assertThat(e.rejections()).hasSize(e.rejected());
        }
    }

    /** The seal the server itself computes for these synthetic terms. */
    private static String seal(String id, String facility) {
        var terms = new Licensing.Terms(Licensing.LicenseType.ENTERPRISE, Set.of(Licensing.Purpose.EPIDEMIOLOGICAL_SURVEILLANCE, Licensing.Purpose.ACADEMIC_CLINICAL_RESEARCH), Licensing.Standard.HIPAA_SAFE_HARBOR, true, true);
        var comp = new Licensing.Compensating(Licensing.Compensation.CASH_XAF, 500, null, null, null, null);
        var a = Licensing.Agreement.draft(id, facility, "Synthetic Facility", "SYN-001", terms, comp, "x", Instant.now());
        return Licensing.seal(a, "Dr Synthetic", "Director", Instant.parse(SIGNED));
    }

    private static String agreement(String id, String facility, String status, String hash, String extra) {
        return "{\"id\":\"" + id + "\",\"facilityId\":\"" + facility + "\",\"facilityName\":\"Synthetic Facility\",\"facilityCode\":\"SYN-001\",\"status\":\"" + status + "\","
                + "\"licenseType\":\"Enterprise Research & Public Health License\",\"purposesAllowed\":[\"academic_clinical_research\",\"epidemiological_surveillance\"],\"complianceStandard\":\"HIPAA_SAFE_HARBOR\","
                + "\"enforceSafeHarborDeidentification\":true,\"prohibitReidentificationClause\":true,\"compensationModel\":\"cash_xaf\",\"cashPerHundredRecordsXaf\":500,"
                + "\"totalRecordsContributed\":4000,\"accruedCompensationBalanceXaf\":15000,\"totalCashDisbursedXaf\":2000,\"totalInKindClaimedValueXaf\":3000,"
                + "\"deliveries\":[{\"id\":\"dlv-" + id + "\",\"agreementId\":\"" + id + "\",\"facilityId\":\"" + facility + "\",\"productId\":\"prod-1\",\"productName\":\"Synthetic Product\",\"partnerName\":\"Synthetic Partner\","
                + "\"quantity\":3,\"totalEquivalentValueXaf\":3000,\"recordsDeducted\":600,\"orderedAt\":\"2026-04-01T08:00:00.000Z\",\"status\":\"in_transit\",\"trackingNumber\":\"TRK-" + id + "\",\"estimatedArrival\":\"2026-04-10T08:00:00.000Z\"}],"
                + "\"signatoryDirectorName\":\"Dr Synthetic\",\"signatoryTitle\":\"Director\",\"signedDate\":\"" + SIGNED + "\",\"legalContractHash\":\"" + hash + "\"" + extra + "}";
    }

    private static String scrub(String id, String extra) {
        return "{\"logId\":\"" + id + "\",\"timestamp\":\"2026-05-01T09:00:00.000Z\",\"operationType\":\"RESEARCH_EXPORT_DOWNLOAD\",\"selectedCategory\":\"clinical_medicine_research\",\"categoryLabel\":\"" + SCRUB_TEXT + "\","
                + "\"outputFormat\":\"csv\",\"recordCount\":120,\"piiFieldsScrubbedCount\":40,\"complianceStandard\":\"HIPAA Safe Harbor\",\"rulesApplied\":[\"names\",\"" + SCRUB_TEXT + "\"],"
                + "\"schemaValidationStatus\":\"VERIFIED\",\"certificateDigestShort\":\"abc123\",\"zeroPhiAttested\":true" + extra + "}";
    }

    private static String pipe(String id, String name, String extra) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"description\":\"d\",\"presetOrigin\":\"custom\",\"pseudonymSalt\":\"" + SALT + "\",\"pseudonymPrefix\":\"SUBJ\",\"ageStrategy\":\"safe_harbor_5yr_90plus\","
                + "\"temporalStrategy\":\"year_only\",\"geoStrategy\":\"region_only\",\"standardRules\":{\"scrubNames\":true,\"scrubPhones\":true,\"scrubEmails\":true,\"scrubDates\":true,\"scrubNationalIds\":true,\"scrubLocations\":true,\"clampOver89\":true},"
                + "\"customRules\":[{\"id\":\"r1\",\"name\":\"Employer\",\"ruleType\":\"regex\",\"pattern\":\"ACME\\\\s+Corp\",\"replacement\":\"[EMPLOYER]\",\"scope\":\"free_text\",\"caseSensitive\":false,\"enabled\":true,\"createdAt\":\"2026-01-01T00:00:00Z\"}],"
                + "\"createdAt\":\"2026-01-01T00:00:00.000Z\",\"updatedAt\":\"2026-01-02T00:00:00.000Z\"" + extra + "}";
    }

    private static String r(String json, String from, String to) { return json.replace(from, to); }

    private static ResearchMigrationService.LegacyExport export() throws Exception {
        String json = "{\"licensingAgreements\":["
                + agreement("agr-1", "fac_r", "active", seal("agr-1", "fac_r"), "")
                + "," + agreement("agr-1", "fac_r", "active", seal("agr-1", "fac_r"), "")                                   // repeated in the file
                + "," + agreement("agr-seal", "fac_r", "active", "SHA256:SIGNED-fac_r-18c2-VALIDATED", "")                   // legacy placeholder seal
                + "," + r(agreement("agr-frac", "fac_r", "active", seal("agr-frac", "fac_r"), ""), "\"accruedCompensationBalanceXaf\":15000", "\"accruedCompensationBalanceXaf\":15000.5")
                + "," + r(agreement("agr-neg", "fac_r", "active", seal("agr-neg", "fac_r"), ""), "\"totalCashDisbursedXaf\":2000", "\"totalCashDisbursedXaf\":-2000")
                + "," + r(agreement("agr-enum", "fac_r", "active", seal("agr-enum", "fac_r"), ""), "\"cash_xaf\"", "\"CASH_XAF\"")
                + "," + r(agreement("agr-date", "fac_r", "active", seal("agr-date", "fac_r"), ""), SIGNED, "yesterday")
                + "," + r(agreement("agr-sum", "fac_r", "active", seal("agr-sum", "fac_r"), ""), "\"totalInKindClaimedValueXaf\":3000", "\"totalInKindClaimedValueXaf\":3001")
                + "," + agreement("agr-other", "fac_elsewhere", "active", seal("agr-other", "fac_elsewhere"), "")
                + "," + r(agreement("agr-pend", "fac_r2", "pending_signature", "SHA256:8f2a1b9c18c2001122334455", ""), "fac_r2", "fac_r")
                + "],\"scrubbingLogs\":["
                + scrub("SCRUB-20260501-101", "")
                + "," + scrub("SCRUB-20260501-101", "")
                + "," + r(scrub("SCRUB-20260501-102", ""), "\"csv\"", "\"xlsx\"")
                + "," + r(scrub("SCRUB-20260501-103", ""), "2026-05-01T09:00:00.000Z", "not a date")
                + "," + r(scrub("SCRUB-20260501-104", ""), "\"recordCount\":120", "\"recordCount\":1.5")
                + "," + r(scrub("SCRUB-20260501-105", ""), "\"categoryLabel\":\"" + SCRUB_TEXT + "\"", "\"categoryLabel\":\"" + SCRUB_TEXT + "x".repeat(200) + "\"")
                + "," + r(scrub("SCRUB-20260501-106", ""), "\"clinical_medicine_research\"", "\"pharmacy_authorized_identified\"")   // identified dataset cannot attest zero PHI
                + "],\"deidentificationPipelines\":["
                + pipe("pipe-1", "Synthetic One", "")
                + "," + pipe("pipe-1", "Synthetic One", "")
                + "," + r(pipe("pipe-nosalt", "No Salt", ""), "\"pseudonymSalt\":\"" + SALT + "\",", "")
                + "," + r(pipe("pipe-blank", "Blank Salt", ""), "\"pseudonymSalt\":\"" + SALT + "\"", "\"pseudonymSalt\":\"  \"")
                + "," + r(pipe("pipe-long", "Long Salt", ""), SALT, SALT + "y".repeat(130))
                + "," + r(pipe("pipe-enum", "Bad Geo", ""), "\"region_only\"", "\"city_only\"")
                + "," + pipe("pipe-dup", "synthetic one", "")
                + "," + r(pipe("pipe-date", "Bad Date", ""), "2026-01-02T00:00:00.000Z", "soon")
                + "]}";
        return JSON.readValue(json, ResearchMigrationService.LegacyExport.class);
    }

    @Test
    void dryRunEqualsRealRunRerunIsIdempotentAndSecretsNeverLeak() throws Exception {
        String t = "ten_r1";
        var export = export();
        var c = admin(t, "*");

        var dry = service.run(c, "fac_r", export, true);
        for (String table : List.of("licensing_agreements", "licence_ledger", "scrubbing_log", "deid_pipeline")) assertThat(count(t, "select count(*) from research_ctms." + table)).as(table).isZero();
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type = 'research_ctms.migration.completed'")).isZero();
        var real = service.run(c, "fac_r", export, false);
        assertThat(counts(dry)).isEqualTo(counts(real));
        assertThat(counts(real)).containsExactly("licensingAgreements:10/1/1/8", "scrubbingLogs:7/1/1/5", "deidentificationPipelines:8/1/1/6");
        sane(dry);
        sane(real);
        assertThat(reasons(real, "licensingAgreements")).contains("agr-seal: seal mismatch", "agr-frac: accruedCompensationBalanceXaf must be a whole, non-negative XAF amount",
                "agr-neg: totalCashDisbursedXaf must be a whole, non-negative XAF amount", "agr-enum: invalid compensationModel", "agr-date: invalid signedDate",
                "agr-sum: totalInKindClaimedValueXaf does not equal the sum of the deliveries", "agr-other: record belongs to another facility", "agr-pend: the facility already has another agreement");
        assertThat(reasons(real, "scrubbingLogs")).contains("SCRUB-20260501-102: invalid outputFormat", "SCRUB-20260501-103: invalid timestamp", "SCRUB-20260501-104: recordCount must be a non-negative whole number",
                "SCRUB-20260501-105: categoryLabel is longer than 200 characters", "SCRUB-20260501-106: an authorised identified export cannot attest zero PHI");
        assertThat(reasons(real, "deidentificationPipelines")).contains("pipe-nosalt: pseudonymSalt is required", "pipe-blank: pseudonymSalt is required", "pipe-long: pseudonymSalt cannot be stored as given",
                "pipe-enum: invalid geoStrategy", "pipe-dup: a live pipeline with this name already exists", "pipe-date: invalid updatedAt");
        assertThat(real.warnings()).isEmpty();

        // no salt or scrubbed text in any reason, the report, the run row or the event
        String reportJson = JSON.writeValueAsString(real) + JSON.writeValueAsString(dry);
        String runRows = tx.execute(c, () -> String.join("\n", app.queryForList("select row_to_json(m)::text from platform.migration_run m", String.class)));
        String eventRows = tx.execute(c, () -> String.join("\n", app.queryForList("select payload::text from platform.outbox_events", String.class)));
        for (String secret : List.of(SALT, SCRUB_TEXT, "city_only", "xlsx", "15000.5")) {
            assertThat(reportJson).doesNotContain(secret);
            assertThat(runRows).doesNotContain(secret);
            assertThat(eventRows).doesNotContain(secret);
        }

        // stored exactly; the seal is the legacy (verified) one, the ledger row is rebuilt from the delivery
        assertThat(count(t, "select count(*) from research_ctms.licensing_agreements where id = 'agr-1' and facility_id = 'fac_r' and consent_status = 'active' and accrued_balance_xaf = 15000 and total_cash_disbursed_xaf = 2000 "
                + "and total_in_kind_claimed_xaf = 3000 and total_records_contributed = 4000 and legal_contract_hash = ? and created_by_actor = 'legacy-import'", seal("agr-1", "fac_r"))).isEqualTo(1);
        assertThat(count(t, "select count(*) from research_ctms.licence_ledger where id = 'dlv-agr-1' and kind = 'in_kind_claim' and amount_xaf = 3000 and records = 600 and reference = 'TRK-agr-1' and quantity = 3 and delivery_status = 'in_transit'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from research_ctms.scrubbing_log where log_id = 'SCRUB-20260501-101' and record_count = 120 and recorded_by_actor = 'legacy-import'")).isEqualTo(1);
        assertThat(count(t, "select count(*) from research_ctms.deid_pipeline where id = 'pipe-1' and pseudonym_salt = ? and jsonb_array_length(custom_rules) = 1", SALT)).isEqualTo(1);
        assertThat(count(t, "select count(*) from platform.outbox_events where event_type = 'research_ctms.migration.completed'")).isEqualTo(1);

        // the ledger and scrubbing log are append-only for the app role
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update research_ctms.licence_ledger set amount_xaf = 1"))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from research_ctms.licence_ledger"))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from research_ctms.scrubbing_log"))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from research_ctms.deid_pipeline"))).isInstanceOf(RuntimeException.class);

        // re-run: everything valid is skipped, nothing duplicated or overwritten
        var again = service.run(c, "fac_r", export, false);
        assertThat(counts(again)).containsExactly("licensingAgreements:10/0/2/8", "scrubbingLogs:7/0/2/5", "deidentificationPipelines:8/0/2/6");
        sane(again);
        assertThat(count(t, "select count(*) from research_ctms.licence_ledger")).isEqualTo(1);

        // a pending legacy agreement with a fabricated seal imports unsigned, with a warning
        var pend = service.run(admin(t, "*"), "fac_p", JSON.readValue("{\"licensingAgreements\":[" + agreement("agr-p", "fac_p", "pending_signature", "SHA256:8f2a1b9c18c2001122334455", "") + "]}",
                ResearchMigrationService.LegacyExport.class), false);
        assertThat(counts(pend)).containsExactly("licensingAgreements:1/1/0/0", "scrubbingLogs:0/0/0/0", "deidentificationPipelines:0/0/0/0");
        assertThat(pend.warnings()).hasSize(1);
        assertThat(count(t, "select count(*) from research_ctms.licensing_agreements where id = 'agr-p' and legal_contract_hash is null and signed_at is null")).isEqualTo(1);

        // one audit row per run, dry runs included
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'research_ctms' and not dry_run")).isEqualTo(3);
        assertThat(count(t, "select count(*) from platform.migration_run where module = 'research_ctms' and dry_run")).isGreaterThanOrEqualTo(1);

        // RLS: another tenant reads nothing, and cannot write into this tenant
        for (String table : List.of("licensing_agreements", "licence_ledger", "scrubbing_log", "deid_pipeline")) assertThat(count("ten_r2", "select count(*) from research_ctms." + table)).as(table).isZero();
        assertThat(count("ten_r2", "select count(*) from platform.migration_run")).isZero();
        var foreign = service.run(admin("ten_r2", "*"), "fac_r", export, false);
        assertThat(counts(foreign)).containsExactly("licensingAgreements:10/1/1/8", "scrubbingLogs:7/1/1/5", "deidentificationPipelines:8/1/1/6");   // its own copy, not a skip of ten_r1's rows
        assertThat(count(t, "select count(*) from research_ctms.deid_pipeline")).isEqualTo(1);
        assertThatThrownBy(() -> tx.execute(admin("ten_r2", "*"), () -> app.update("insert into research_ctms.scrubbing_log (tenant_id, log_id, occurred_at, operation_type, selected_category, category_label, output_format, record_count, "
                + "pii_fields_scrubbed_count, compliance_standard, rules_applied, schema_validation_status, certificate_digest_short, zero_phi_attested, recorded_by_actor) values ('ten_r1','X',now(),'RESEARCH_EXPORT_DOWNLOAD',"
                + "'clinical_medicine_research','l','csv',1,1,'s','[]','VERIFIED','d',true,'a')"))).isInstanceOf(RuntimeException.class);

        // admin only, facility ABAC, facility required
        assertThatThrownBy(() -> service.run(new TenantContext(t, Set.of("*"), "u", Set.of("research_officer"), false), "fac_r", export, true)).isInstanceOf(ResearchException.class).hasMessageContaining("role");
        assertThatThrownBy(() -> service.run(admin(t, "fac_x"), "fac_r", export, true)).isInstanceOf(ResearchException.class).hasMessageContaining("facility");
        assertThatThrownBy(() -> service.run(c, " ", export, true)).isInstanceOf(ResearchException.class);
    }

    private static org.springframework.test.web.servlet.ResultActions send(String body) throws Exception {
        return mvc.perform(post("/api/v1/research-ctms/migrations").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void endpointIsAdminOnlyFlagGatedAndReturnsTheReport() throws Exception {
        String body = "{\"facilityId\":\"fac_h\",\"dryRun\":true,\"data\":{\"deidentificationPipelines\":[" + pipe("pipe-h", "Http", "") + "],\"invoices\":[]}}";
        TenantContextHolder.set(admin("ten_r3", "*"));
        send(body).andExpect(status().isNotFound());                                   // flag off
        TenantContextHolder.set(new TenantContext("ten_r1", Set.of("*"), "u", Set.of("clinician"), false));
        send(body).andExpect(status().isForbidden());
        TenantContextHolder.set(admin("ten_r1", "*"));
        send(body).andExpect(status().isOk()).andExpect(jsonPath("$.module").value("research_ctms")).andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.reconciled").value(true)).andExpect(jsonPath("$.entities[2].imported").value(1)).andExpect(jsonPath("$.entities.length()").value(3));
        assertThat(count("ten_r1", "select count(*) from research_ctms.deid_pipeline where id = 'pipe-h'")).isZero();
        send("{\"dryRun\":true,\"data\":{}}").andExpect(status().isBadRequest());
    }
}
