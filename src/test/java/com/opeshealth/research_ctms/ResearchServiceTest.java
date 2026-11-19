package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.research_ctms.api.LicensingAgreementsController;
import com.opeshealth.research_ctms.api.PipelinesController;
import com.opeshealth.research_ctms.api.ResearchDtos;
import com.opeshealth.research_ctms.api.ResearchProblemAdvice;
import com.opeshealth.research_ctms.api.ScrubbingLogsController;
import com.opeshealth.research_ctms.application.InKindCatalog;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.application.ResearchService;
import com.opeshealth.research_ctms.application.ResearchService.AgreementInput;
import com.opeshealth.research_ctms.application.ResearchService.AgreementUpdate;
import com.opeshealth.research_ctms.application.ResearchService.PipelineInput;
import com.opeshealth.research_ctms.application.ResearchService.RuleInput;
import com.opeshealth.research_ctms.application.ResearchService.ScrubbingInput;
import com.opeshealth.research_ctms.domain.DeidPipelines.*;
import com.opeshealth.research_ctms.domain.Licensing;
import com.opeshealth.research_ctms.domain.Licensing.*;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.*;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Data-licensing agreements, scrubbing log and de-identification pipeline configuration on real PostgreSQL as the NOBYPASSRLS app role: services (RLS read+write, roles, facility scope, idempotency, money
 * invariants, append-only tables, golden-vector parity with the TypeScript arithmetic plus a mutation check) and the HTTP layer.
 */
class ResearchServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RlsTenantScopedTransactions tx;
    private static ResearchService svc;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final InKindCatalog CATALOG = InKindCatalog.fromClasspath();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ResearchServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rs_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_r' || g, 'R' || g FROM generate_series(1, 40) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_r39','api.research_ctms',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rs_login", "postgres"), "rs_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        svc = new ResearchService(tx, new JdbcResearchRepository(app), new OutboxResearchEvents(app), new JdbcIdempotencyKeys(app), CATALOG, Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new LicensingAgreementsController(svc, flags), new ScrubbingLogsController(svc, flags), new PipelinesController(svc, flags)).setControllerAdvice(new ResearchProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, Set<String> facilities) { return new TenantContext(tenant, facilities, "u-" + role, Set.of(role), false); }
    private static TenantContext admin(String tenant) { return ctx(tenant, "admin", Set.of("*")); }
    private static void as(String tenant, String role) { TenantContextHolder.set(new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false)); }

    private static AgreementInput agreement(String facility, long rate) {
        return new AgreementInput(facility, "Hopital " + facility, "CODE-" + facility, LicenseType.ENTERPRISE, Set.of(Purpose.EPIDEMIOLOGICAL_SURVEILLANCE, Purpose.ACADEMIC_CLINICAL_RESEARCH), Standard.HIPAA_SAFE_HARBOR, null, null,
                Compensation.HYBRID_SPLIT, rate, 50, 50, "partner-laborex", InKindCategory.MEDICATIONS);
    }

    private static Agreement active(TenantContext a, String facility, long rate, String key) {
        svc.createAgreement(a, agreement(facility, rate), key);
        return svc.sign(a, facility, "Director", "DG");
    }

    private static ResearchException fail(Runnable r) {
        try { r.run(); } catch (ResearchException e) { return e; }
        throw new AssertionError("expected ResearchException");
    }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    // ---- agreements ------------------------------------------------------------------------------------------------------
    @Test
    void agreementStartsEmptyUnsignedAndIsSealedWithARealHashOnSigning() {
        var a = admin("ten_r1");
        var d = svc.createAgreement(a, agreement("f1", 500), "c1");
        assertThat(d.status()).isEqualTo(Status.PENDING_SIGNATURE);                                  // TypeScript invented 4,200 records and 21,000 XAF
        assertThat(d.accruedBalanceXaf()).isZero();
        assertThat(d.totalRecordsContributed()).isZero();
        assertThat(d.signedAt()).isNull();
        assertThat(d.contractHash()).isNull();
        assertThat(d.terms().enforceSafeHarbor()).isTrue();
        assertThat(d.terms().prohibitReidentification()).isTrue();
        assertThat(svc.createAgreement(a, agreement("f1", 500), "c1").id()).isEqualTo(d.id());       // idempotent replay
        assertThat(fail(() -> svc.createAgreement(a, agreement("f1", 400), "c1")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.createAgreement(a, agreement("f1", 400), "c2")).kind()).isEqualTo(Kind.INVALID);   // one agreement per facility
        var s = svc.sign(a, "f1", "Prof. Director", "Directeur General");
        assertThat(s.status()).isEqualTo(Status.ACTIVE);
        assertThat(s.contractHash()).matches("^SHA256:[0-9a-f]{64}$");
        assertThat(s.contractHash()).isEqualTo(Licensing.seal(d, "Prof. Director", "Directeur General", s.signedAt()));      // recomputable from the sealed terms
        assertThat(fail(() -> svc.sign(a, "f1", "X", "Y")).kind()).isEqualTo(Kind.INVALID);          // already signed
        assertThat(fail(() -> svc.sign(a, "nope", "X", "Y")).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void agreementValidationAndTheTermsFreezeAfterSigning() {
        var a = admin("ten_r2");
        assertThat(fail(() -> svc.createAgreement(a, agreement("f1", 0), "v1")).kind()).isEqualTo(Kind.INVALID);                    // price must be explicit and positive
        assertThat(fail(() -> svc.createAgreement(a, new AgreementInput("f1", "n", "c", LicenseType.ENTERPRISE, Set.of(), Standard.HIPAA_SAFE_HARBOR, null, null, Compensation.CASH_XAF, 500L, null, null, null, null), "v2")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.createAgreement(a, new AgreementInput("f1", "n", "c", LicenseType.ENTERPRISE, Set.of(Purpose.SUPPLY_CHAIN_LOGISTICS), Standard.HIPAA_SAFE_HARBOR, null, null, Compensation.HYBRID_SPLIT, 500L, 60, 60, null, null), "v3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.createAgreement(a, new AgreementInput("f1", "n", "c", LicenseType.ENTERPRISE, Set.of(Purpose.SUPPLY_CHAIN_LOGISTICS), Standard.HIPAA_SAFE_HARBOR, null, null, Compensation.CASH_XAF, 500L, null, null, "partner-unknown", null), "v4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.createAgreement(a, new AgreementInput("f1", " ", "c", LicenseType.ENTERPRISE, Set.of(Purpose.SUPPLY_CHAIN_LOGISTICS), Standard.HIPAA_SAFE_HARBOR, null, null, Compensation.CASH_XAF, 500L, null, null, null, null), "v5")).kind()).isEqualTo(Kind.INVALID);
        svc.createAgreement(a, agreement("f1", 500), "v6");
        var u = svc.updateAgreement(a, "f1", new AgreementUpdate(LicenseType.ACADEMIC_NON_PROFIT, Set.of(Purpose.PHARMACOVIGILANCE_AMR), null, null, null, null, "partner-cename", InKindCategory.DIAGNOSTIC));
        assertThat(u.terms().licenseType()).isEqualTo(LicenseType.ACADEMIC_NON_PROFIT);               // before signing the terms may change
        assertThat(u.compensation().preferredPartnerId()).isEqualTo("partner-cename");
        assertThat(fail(() -> svc.updateAgreement(a, "f1", new AgreementUpdate(null, null, null, Compensation.HYBRID_SPLIT, 30, 30, null, null))).kind()).isEqualTo(Kind.INVALID);
        svc.sign(a, "f1", "D", "DG");
        var pref = svc.updateAgreement(a, "f1", new AgreementUpdate(null, null, null, Compensation.CASH_XAF, null, null, null, null));   // compensation preferences stay editable
        assertThat(pref.compensation().model()).isEqualTo(Compensation.CASH_XAF);
        assertThat(pref.contractHash()).isNotNull();
        assertThat(fail(() -> svc.updateAgreement(a, "f1", new AgreementUpdate(LicenseType.ENTERPRISE, null, null, null, null, null, null, null))).kind()).isEqualTo(Kind.INVALID);   // sealed terms frozen
        assertThat(fail(() -> svc.updateAgreement(a, "f1", new AgreementUpdate(null, Set.of(Purpose.COMMERCIAL_AI_TRAINING), null, null, null, null, null, null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.updateAgreement(a, "f1", new AgreementUpdate(null, null, null, null, null, null, "partner-unknown", null))).kind()).isEqualTo(Kind.INVALID);
        // database guards hold when the service is bypassed
        assertThatThrownBy(() -> owner.update("update research_ctms.licensing_agreements set consent_status = 'active', signed_at = null where tenant_id = 'ten_r2'")).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> owner.update("update research_ctms.licensing_agreements set accrued_balance_xaf = -1 where tenant_id = 'ten_r2'")).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> owner.update("update research_ctms.licensing_agreements set consent_status = 'revoked' where tenant_id = 'ten_r2'")).isInstanceOf(Exception.class);
    }

    @Test
    void accrualIsWholeXafWithAnExactCarriedRemainderAndMoneyNeverGoesNegative() {
        var a = admin("ten_r3");
        active(a, "f1", 250, "m1");                                                                  // 250 XAF per hundred records
        var s1 = svc.accrueRecords(a, "f1", 3);                                                      // 750 units -> 7 XAF, 50 carried (TypeScript: 7.5)
        assertThat(s1.accruedBalanceXaf()).isEqualTo(7);
        assertThat(s1.accrualRemainder()).isEqualTo(50);
        var s2 = svc.accrueRecords(a, "f1", 1);                                                      // 50 + 250 = 300 -> 3 XAF
        assertThat(s2.accruedBalanceXaf()).isEqualTo(10);
        assertThat(s2.accrualRemainder()).isZero();
        assertThat(s2.totalRecordsContributed()).isEqualTo(4);
        assertThat(fail(() -> svc.accrueRecords(a, "f1", 0)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.accrueRecords(a, "f1", -5)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.cashPayout(a, "f1", 11, "mobile_money", "237600000000", "p1")).kind()).isEqualTo(Kind.INVALID);   // more than the balance
        assertThat(fail(() -> svc.cashPayout(a, "f1", 0, "mobile_money", "237600000000", "p2")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.cashPayout(a, "f1", -1, "mobile_money", "237600000000", "p3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.cashPayout(a, "f1", 5, " ", "237600000000", "p4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.cashPayout(a, "f1", 5, "mobile_money", " ", "p5")).kind()).isEqualTo(Kind.INVALID);
        var payout = svc.cashPayout(a, "f1", 4, "Mobile_Money", "237600001234", "p6");
        assertThat(payout.balanceAfterXaf()).isEqualTo(6);
        assertThat(payout.accountHint()).isEqualTo("****1234");                                      // the full wallet number is not stored
        assertThat(payout.reference()).startsWith("PAYOUT-");                                         // a ledger reference, not a fabricated MoMo transaction id
        assertThat(owner.queryForObject("select count(*) from research_ctms.licence_ledger where tenant_id = 'ten_r3' and account_hint like '%2376%'", Integer.class)).isZero();
        assertThat(svc.cashPayout(a, "f1", 4, "Mobile_Money", "237600001234", "p6").id()).isEqualTo(payout.id());   // replay: no second deduction
        assertThat(svc.getAgreement(a, "f1").accruedBalanceXaf()).isEqualTo(6);
        assertThat(svc.getAgreement(a, "f1").totalCashDisbursedXaf()).isEqualTo(4);
        assertThat(fail(() -> svc.cashPayout(a, "f1", 5, "mobile_money", "237600001234", "p6")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(svc.ledger(a, "f1", null, 50).items()).extracting(e -> e.kind()).containsExactlyInAnyOrder("accrual", "accrual", "cash_payout");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update research_ctms.licence_ledger set amount_xaf = 1"))).isInstanceOf(Exception.class);     // insert-only
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from research_ctms.licence_ledger"))).isInstanceOf(Exception.class);
        // not signed: nothing can be paid or claimed (TypeScript allowed it)
        svc.createAgreement(a, agreement("f2", 500), "m2");
        assertThat(fail(() -> svc.cashPayout(a, "f2", 1, "mobile_money", "x", "p7")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.claimInKind(a, "f2", "prod-med-act", 1, "p8")).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void inKindClaimsDeductTheCataloguedValueRespectPartnerLeadTimeAndRejectBadQuantities() {
        var a = admin("ten_r4");
        active(a, "f1", 500, "k1");
        svc.accrueRecords(a, "f1", 1000);                                                            // 5,000 XAF
        var act = CATALOG.product("prod-med-act").orElseThrow();
        assertThat(act.unitValueXaf()).isEqualTo(35000);
        assertThat(fail(() -> svc.claimInKind(a, "f1", "prod-med-act", 1, "c1")).kind()).isEqualTo(Kind.INVALID);                   // 35,000 > 5,000
        svc.accrueRecords(a, "f1", 14000);                                                           // +70,000 -> 75,000
        assertThat(fail(() -> svc.claimInKind(a, "f1", "prod-med-act", 0, "c2")).kind()).isEqualTo(Kind.INVALID);                   // TypeScript accepted 0 ...
        assertThat(fail(() -> svc.claimInKind(a, "f1", "prod-med-act", -3, "c3")).kind()).isEqualTo(Kind.INVALID);                  // ... and negatives, which would have credited the balance
        assertThat(fail(() -> svc.claimInKind(a, "f1", "prod-unknown", 1, "c4")).kind()).isEqualTo(Kind.NOT_FOUND);
        var claim = svc.claimInKind(a, "f1", "prod-med-act", 2, "c5");
        assertThat(claim.amountXaf()).isEqualTo(70000);
        assertThat(claim.records()).isEqualTo(140);
        assertThat(claim.balanceAfterXaf()).isEqualTo(5000);
        assertThat(claim.deliveryStatus()).isEqualTo("in_transit");
        assertThat(claim.reference()).matches("^LBX-CMR-[0-9]{5}-SHIP$");
        int lead = CATALOG.partner(act.partnerId()).orElseThrow().deliveryLeadDays();
        assertThat(java.time.Duration.between(claim.createdAt(), claim.estimatedArrival()).toDays()).isEqualTo(lead);                // the partner's own lead time, not a fixed five days
        assertThat(svc.claimInKind(a, "f1", "prod-med-act", 2, "c5").id()).isEqualTo(claim.id());                                      // replay: no double deduction
        assertThat(svc.getAgreement(a, "f1").accruedBalanceXaf()).isEqualTo(5000);
        assertThat(svc.getAgreement(a, "f1").totalInKindClaimedXaf()).isEqualTo(70000);
        assertThat(fail(() -> svc.claimInKind(a, "f1", "prod-med-act", 1, "c6")).kind()).isEqualTo(Kind.INVALID);                   // 35,000 > remaining 5,000
        svc.accrueRecords(a, "f1", 8000);                                                                                               // +40,000 -> 45,000
        var tracking = svc.claimInKind(a, "f1", "prod-med-ivfluids", 1, "c7");                                                         // another partner: its own prefix and counter
        assertThat(tracking.reference()).matches("^(LBX|CNM|BMD)-CMR-[0-9]{5}-SHIP$");
        var out = new Product("p-x", "partner-cename", "CENAME", "Out of stock thing", InKindCategory.MEDICATIONS, "SKU", 1000, 2, false);
        assertThatThrownBy(() -> Licensing.claim(out, 1)).isInstanceOf(Licensing.LicensingValidationException.class);                  // TypeScript ignored stock
        assertThat(Licensing.claim(act, 3)).isEqualTo(new Licensing.Claim(105000, 210));
        assertThat(Licensing.trackingPrefix("partner-laborex")).isEqualTo("LBX");
        assertThat(Licensing.trackingPrefix("partner-cename")).isEqualTo("CNM");
        assertThat(Licensing.trackingPrefix("partner-biomed")).isEqualTo("BMD");
        }

    // ---- parity with the TypeScript arithmetic (golden vectors from the REAL offline engine) --------------------------------------
    /** Replays the TypeScript scenario on a Java agreement; returns the steps where Java and TypeScript disagree. */
    private List<String> replay(String tenant, long rate) throws Exception {
        JsonNode doc = JSON.readTree(readFile("src/test/resources/golden/licensing-vectors.json"));
        var a = admin(tenant);
        active(a, "f1", rate, "g-" + tenant);
        JsonNode start = doc.get("start");
        owner.update("update research_ctms.licensing_agreements set accrued_balance_xaf = ?, total_records_contributed = ?, total_cash_disbursed_xaf = ?, total_in_kind_claimed_xaf = ? where tenant_id = ? and facility_id = 'f1'",
                start.get("balance").asLong(), start.get("records").asLong(), start.get("cash").asLong(), start.get("inKind").asLong(), tenant);
        List<String> mismatches = new ArrayList<>();
        int i = 0;
        for (JsonNode step : doc.get("steps")) {
            i++;
            String op = step.get("op").asString();
            boolean expectOk = step.get("success").asBoolean();
            boolean ok;
            try {
                switch (op) {
                    case "claim" -> {
                        var e = svc.claimInKind(a, "f1", step.get("productId").asString(), step.get("quantity").asInt(), "g" + i);
                        ok = true;
                        JsonNode d = step.get("delivery");
                        if (d == null || d.isNull() || e.amountXaf() != d.get("totalEquivalentValueXaf").asLong() || e.records() != d.get("recordsDeducted").asLong()) mismatches.add("step " + i + " claim value");
                    }
                    case "payout" -> { svc.cashPayout(a, "f1", step.get("amountXaf").asLong(), "mobile_money", "acct1234", "g" + i); ok = true; }
                    default -> { svc.accrueRecords(a, "f1", step.get("count").asLong()); ok = true; }
                }
            } catch (ResearchException e) {
                ok = false;
            }
            if (ok != expectOk) mismatches.add("step " + i + " " + op + " success " + ok + " vs " + expectOk);
            Agreement after = svc.getAgreement(a, "f1");
            JsonNode exp = step.get("after");
            if (after.accruedBalanceXaf() != exp.get("balance").asLong() || after.totalRecordsContributed() != exp.get("records").asLong() || after.totalCashDisbursedXaf() != exp.get("cash").asLong()
                    || after.totalInKindClaimedXaf() != exp.get("inKind").asLong()) mismatches.add("step " + i + " " + op + " state");
        }
        return mismatches;
    }

    private static String readFile(String path) throws Exception { return java.nio.file.Files.readString(java.nio.file.Path.of(path)); }

    @Test
    void compensationArithmeticMatchesTheTypeScriptGoldenVectorsAndTheCheckCanFail() throws Exception {
        assertThat(replay("ten_r5", 500)).isEmpty();
        // mutation check: a different rate must be caught by the same vectors, so the test is able to fail
        assertThat(replay("ten_r6", 501)).isNotEmpty();
    }

    // ---- isolation, roles, facility scope -----------------------------------------------------------------------------------------
    @Test
    void tenantIsolationRolesAndFacilityScope() {
        var a = admin("ten_r7");
        active(a, "f1", 500, "i1");
        svc.accrueRecords(a, "f1", 100);
        var other = admin("ten_r8");
        assertThat(svc.agreements(other, null, 50).items()).isEmpty();                                              // RLS read isolation
        assertThat(fail(() -> svc.getAgreement(other, "f1")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.sign(other, "f1", "x", "y")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(tx.execute(other, () -> app.update("update research_ctms.licensing_agreements set accrued_balance_xaf = 99999999 where tenant_id = 'ten_r7'"))).isZero();   // RLS write isolation
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into research_ctms.licence_ledger (tenant_id,id,facility_id,agreement_id,kind,amount_xaf,balance_after_xaf,reference,actor,created_at) values ('ten_r7','l','f1','x','accrual',1,1,'r','u',now())"))).isInstanceOf(Exception.class);
        assertThat(svc.getAgreement(a, "f1").accruedBalanceXaf()).isEqualTo(500);

        var research = ctx("ten_r7", "research_officer", Set.of("*"));
        assertThat(svc.getAgreement(research, "f1").facilityId()).isEqualTo("f1");                                  // may read ...
        assertThat(fail(() -> svc.accrueRecords(research, "f1", 1)).kind()).isEqualTo(Kind.FORBIDDEN);               // ... not move money
        assertThat(fail(() -> svc.cashPayout(research, "f1", 1, "m", "a", "r1")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.sign(research, "f1", "x", "y")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.createAgreement(research, agreement("f9", 500), "r2")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.getAgreement(ctx("ten_r7", "clinician", Set.of("*")), "f1")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.getAgreement(ctx("ten_r7", "patient", Set.of("*")), "f1")).kind()).isEqualTo(Kind.FORBIDDEN);

        var f2 = ctx("ten_r7", "admin", Set.of("f2"));                                                              // facility scope
        assertThat(fail(() -> svc.getAgreement(f2, "f1")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> svc.cashPayout(f2, "f1", 1, "m", "a", "r3")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> svc.createAgreement(f2, agreement("f1x", 500), "r4")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.agreements(f2, null, 50).items()).isEmpty();
        assertThat(svc.agreements(a, null, 50).items()).hasSize(1);
    }

    // ---- scrubbing log -----------------------------------------------------------------------------------------------------
    private static ScrubbingInput scrub(Category c, boolean zeroPhi, Instant at) {
        return new ScrubbingInput(Operation.RESEARCH_EXPORT_DOWNLOAD, c, "Label", Format.CSV, 120, 45, "HIPAA_SAFE_HARBOR", List.of("names", "phones"), Validation.VERIFIED, "ab12cd34", zeroPhi, at);
    }

    @Test
    void scrubbingLogIsAppendOnlyNumberedPerDayFromOneHundredAndOneAndNeverAttestsZeroPhiForIdentifiedData() {
        var a = ctx("ten_r9", "clinician", Set.of("f1"));                                                           // RESEARCH_DEID_EXPORT holder
        Instant day = Instant.parse("2031-05-06T10:00:00Z");
        var e1 = svc.recordScrubbing(a, scrub(Category.CLINICAL_MEDICINE_RESEARCH, true, day));
        var e2 = svc.recordScrubbing(a, scrub(Category.CLINICAL_MEDICINE_RESEARCH, true, day.plusSeconds(60)));
        var e3 = svc.recordScrubbing(a, scrub(Category.PHARMACY_SAFE_HARBOR, true, day.plusSeconds(3600 * 24)));
        assertThat(e1.logId()).isEqualTo("SCRUB-20310506-101");
        assertThat(e2.logId()).isEqualTo("SCRUB-20310506-102");                                                      // list length would repeat after any loss; the counter does not
        assertThat(e3.logId()).isEqualTo("SCRUB-20310507-101");
        assertThat(e1.recordedByActor()).isEqualTo("u-clinician");
        assertThat(fail(() -> svc.recordScrubbing(a, scrub(Category.PHARMACY_AUTHORIZED_IDENTIFIED, true, day))).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.recordScrubbing(a, scrub(Category.PHARMACY_AUTHORIZED_IDENTIFIED, false, day)).zeroPhiAttested()).isFalse();
        assertThat(fail(() -> svc.recordScrubbing(a, new ScrubbingInput(Operation.RESEARCH_EXPORT_DOWNLOAD, Category.CLINICAL_MEDICINE_RESEARCH, " ", Format.CSV, 1, 1, "S", List.of(), Validation.VERIFIED, "d", true, day))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.recordScrubbing(a, new ScrubbingInput(Operation.RESEARCH_EXPORT_DOWNLOAD, Category.CLINICAL_MEDICINE_RESEARCH, "L", Format.CSV, -1, 1, "S", List.of(), Validation.VERIFIED, "d", true, day))).kind()).isEqualTo(Kind.INVALID);
        var page = svc.scrubbingLog(a, null, null, null, 2);
        assertThat(page.items()).hasSize(2);
        assertThat(page.nextCursor()).isNotNull();
        assertThat(svc.scrubbingLog(a, null, null, page.nextCursor(), 10).items()).isNotEmpty();
        assertThat(svc.scrubbingLog(a, Category.PHARMACY_SAFE_HARBOR, null, null, 10).items()).extracting(Entry::logId).containsExactly("SCRUB-20310507-101");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update research_ctms.scrubbing_log set record_count = 0"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from research_ctms.scrubbing_log"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> owner.update("update research_ctms.scrubbing_log set output_format = 'xml' where tenant_id = 'ten_r9'")).isInstanceOf(Exception.class);
        var other = ctx("ten_r10", "admin", Set.of("*"));                                                           // isolation
        assertThat(svc.scrubbingLog(other, null, null, null, 50).items()).isEmpty();
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into research_ctms.scrubbing_log (tenant_id,log_id,occurred_at,operation_type,selected_category,category_label,output_format,record_count,pii_fields_scrubbed_count,compliance_standard,rules_applied,schema_validation_status,certificate_digest_short,zero_phi_attested,recorded_by_actor) values ('ten_r9','x',now(),'RESEARCH_EXPORT_DOWNLOAD','clinical_medicine_research','l','csv',1,1,'s','[]','VERIFIED','d',true,'u')"))).isInstanceOf(Exception.class);
        assertThat(fail(() -> svc.recordScrubbing(ctx("ten_r9", "patient", Set.of("f1")), scrub(Category.CLINICAL_MEDICINE_RESEARCH, true, day))).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.scrubbingLog(ctx("ten_r9", "fhir_partner", Set.of("f1")), null, null, null, 10)).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    // ---- pipelines ---------------------------------------------------------------------------------------------------------
    private static PipelineInput pipe(String name, Origin origin, String salt, List<RuleInput> rules) {
        return new PipelineInput(name, "d", origin, salt, "PT", Age.SAFE_HARBOR_5YR_90PLUS, Temporal.YEAR_QUARTER_OFFSET, Geo.REGION_ONLY, new StandardRules(true, true, true, true, true, true, true), rules);
    }

    private static RuleInput rule(String pattern, RuleType type) { return new RuleInput(null, "Employer", null, type, pattern, "[EMPLOYER_REDACTED]", Scope.FREE_TEXT, false, true); }

    @Test
    void pipelineConfigurationNamesRegexSafetyWriteOnlySaltRetirementInsteadOfDeletion() throws Exception {
        var a = admin("ten_r11");
        var p = svc.savePipeline(a, pipe("Ward names", Origin.CUSTOM, "s3cret-salt", List.of(rule("Acme\\s+Ltd", RuleType.REGEX))), "pp1");
        assertThat(p.id()).isNotBlank();                                                                            // server-generated (TypeScript trusted the client id)
        assertThat(p.customRules().get(0).id()).isNotBlank();
        assertThat(svc.savePipeline(a, pipe("Ward names", Origin.CUSTOM, "s3cret-salt", List.of(rule("Acme\\s+Ltd", RuleType.REGEX))), "pp1").id()).isEqualTo(p.id());
        assertThat(fail(() -> svc.savePipeline(a, pipe("ward NAMES", Origin.CUSTOM, "x", null), "pp2")).kind()).isEqualTo(Kind.INVALID);               // unique name, case-insensitive
        assertThat(fail(() -> svc.savePipeline(a, pipe("Bad regex", Origin.CUSTOM, "x", List.of(rule("([unclosed", RuleType.REGEX))), "pp3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.savePipeline(a, pipe("Long", Origin.CUSTOM, "x", List.of(rule("a".repeat(501), RuleType.REGEX))), "pp4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.savePipeline(a, pipe("Keywords", Origin.CUSTOM, "x", List.of(rule("([unclosed", RuleType.KEYWORD_LIST))), "pp5").customRules()).hasSize(1);   // only regex rules must compile
        var generated = svc.savePipeline(a, pipe("Generated salt", Origin.CUSTOM, null, null), "pp6");
        assertThat(generated.pseudonymSalt()).hasSize(64);                                                          // random, not a hard-coded constant as in the TypeScript presets
        var json = JSON.writeValueAsString(ResearchDtos.view(p));
        assertThat(json).doesNotContain("s3cret-salt").doesNotContain("pseudonymSalt\":\"");                        // write-only
        assertThat(JSON.readTree(json).get("hasPseudonymSalt").asBoolean()).isTrue();
        assertThat(fail(() -> svc.updatePipeline(a, p.id(), pipe("Ward names v2", Origin.CUSTOM, null, List.of()), null)).kind()).isEqualTo(Kind.PRECONDITION_REQUIRED);   // If-Match required
        assertThat(fail(() -> svc.updatePipeline(a, p.id(), pipe("Ward names v2", Origin.CUSTOM, null, List.of()), 7L)).kind()).isEqualTo(Kind.PRECONDITION_FAILED);      // stale version
        var u = svc.updatePipeline(a, p.id(), pipe("Ward names v2", Origin.HIPAA_SAFE_HARBOR, null, List.of()), p.version());
        assertThat(u.id()).isEqualTo(p.id());                                                                       // updated in place, not a new pipeline
        assertThat(u.name()).isEqualTo("Ward names v2");
        assertThat(u.origin()).isEqualTo(Origin.CUSTOM);                                                            // origin is fixed at creation
        assertThat(u.pseudonymSalt()).isEqualTo("s3cret-salt");                                                     // omitted salt keeps the stored one
        assertThat(u.version()).isEqualTo(2);
        var builtIn = svc.savePipeline(a, pipe("Safe harbor", Origin.HIPAA_SAFE_HARBOR, "x", null), "pp7");
        assertThat(fail(() -> svc.retirePipeline(a, builtIn.id())).kind()).isEqualTo(Kind.INVALID);                 // built-ins stay protected as in the TypeScript
        var retired = svc.retirePipeline(a, p.id());
        assertThat(retired.retired()).isTrue();
        assertThat(fail(() -> svc.retirePipeline(a, p.id())).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.updatePipeline(a, p.id(), pipe("again", Origin.CUSTOM, null, null), retired.version())).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.pipelines(a, null, false, null, 50).items()).extracting(Pipeline::id).doesNotContain(p.id());
        assertThat(svc.pipelines(a, null, true, null, 50).items()).extracting(Pipeline::id).contains(p.id());
        svc.savePipeline(a, pipe("Ward names v2", Origin.CUSTOM, "x", null), "pp8");                                // a retired pipeline frees its name
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from research_ctms.deid_pipeline"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> owner.update("update research_ctms.deid_pipeline set geo_strategy = 'moon' where tenant_id = 'ten_r11'")).isInstanceOf(Exception.class);
        var other = admin("ten_r12");                                                                               // isolation read + write
        assertThat(svc.pipelines(other, null, true, null, 50).items()).isEmpty();
        assertThat(fail(() -> svc.getPipeline(other, p.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.retirePipeline(other, builtIn.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(tx.execute(other, () -> app.update("update research_ctms.deid_pipeline set name = 'hijack' where tenant_id = 'ten_r11'"))).isZero();
        var viewer = ctx("ten_r11", "research_officer", Set.of("*"));
        assertThat(svc.pipelines(viewer, null, false, null, 50).items()).isNotEmpty();
        assertThat(svc.savePipeline(viewer, pipe("By officer", Origin.CUSTOM, null, null), "pp9").name()).isEqualTo("By officer");
        assertThat(fail(() -> svc.pipelines(ctx("ten_r11", "clinician", Set.of("*")), null, false, null, 50)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.savePipeline(ctx("ten_r11", "saas_admin", Set.of("*")), pipe("x", Origin.CUSTOM, null, null), "pp10")).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    // ---- HTTP ---------------------------------------------------------------------------------------------------------------
    @Test
    void httpFlagOffIs404AndTheTypedFlowsWorkWhenOn() throws Exception {
        as("ten_r38", "admin");
        mvc.perform(get("/api/v1/research-ctms/licensing-agreements")).andExpect(status().isNotFound());           // flag default OFF
        mvc.perform(get("/api/v1/research-ctms/scrubbing-logs")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/research-ctms/pipelines")).andExpect(status().isNotFound());
        as("ten_r39", "admin");
        String agr = "{\"facilityId\":\"f1\",\"facilityName\":\"H\",\"facilityCode\":\"C\",\"licenseType\":\"Enterprise Research & Public Health License\",\"purposesAllowed\":[\"epidemiological_surveillance\"],"
                + "\"complianceStandard\":\"HIPAA_SAFE_HARBOR\",\"compensationModel\":\"cash_xaf\",\"cashPerHundredRecordsXaf\":500}";
        send("/api/v1/research-ctms/licensing-agreements", agr, null).andExpect(status().isBadRequest());           // Idempotency-Key required
        var created = body(send("/api/v1/research-ctms/licensing-agreements", agr, "h1").andExpect(status().isCreated()));
        assertThat(created.get("status").asString()).isEqualTo("pending_signature");
        assertThat(created.get("accruedCompensationBalanceXaf").asLong()).isZero();
        send("/api/v1/research-ctms/licensing-agreements", agr.replace("\"HIPAA_SAFE_HARBOR\"", "\"BOGUS\""), "h2").andExpect(status().isBadRequest());
        send("/api/v1/research-ctms/licensing-agreements/f1/cash-payouts", "{\"amountXaf\":5,\"payoutMethod\":\"momo\",\"accountDetails\":\"1234\"}", "h3").andExpect(status().isBadRequest());   // not signed
        var signed = body(send("/api/v1/research-ctms/licensing-agreements/f1/signature", "{\"signatoryDirectorName\":\"D\",\"signatoryTitle\":\"DG\"}", null).andExpect(status().isOk()));
        assertThat(signed.get("legalContractHash").asString()).startsWith("SHA256:");
        mvc.perform(put("/api/v1/research-ctms/licensing-agreements/f1").contentType(MediaType.APPLICATION_JSON).content("{\"compensationModel\":\"cash_xaf\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/research-ctms/licensing-agreements/f1")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/research-ctms/licensing-agreements/f1/ledger")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/research-ctms/licensing-agreements/nope")).andExpect(status().isNotFound());
        send("/api/v1/research-ctms/licensing-agreements/f1/in-kind-claims", "{\"productId\":\"prod-med-act\",\"quantity\":1}", null).andExpect(status().isBadRequest());     // key required
        send("/api/v1/research-ctms/licensing-agreements/f1/in-kind-claims", "{\"productId\":\"prod-med-act\",\"quantity\":1}", "h4").andExpect(status().isBadRequest());     // balance 0
        send("/api/v1/research-ctms/licensing-agreements/f1/cash-payouts", "{\"payoutMethod\":\"momo\",\"accountDetails\":\"1234\"}", "h5").andExpect(status().isBadRequest());   // amount required

        String log = "{\"operationType\":\"RESEARCH_EXPORT_DOWNLOAD\",\"selectedCategory\":\"clinical_medicine_research\",\"categoryLabel\":\"L\",\"outputFormat\":\"csv\",\"recordCount\":5,\"piiFieldsScrubbedCount\":2,"
                + "\"complianceStandard\":\"HIPAA_SAFE_HARBOR\",\"rulesApplied\":[\"names\"],\"schemaValidationStatus\":\"VERIFIED\",\"certificateDigestShort\":\"ab12\",\"zeroPhiAttested\":true}";
        var rec = body(send("/api/v1/research-ctms/scrubbing-logs", log, null).andExpect(status().isCreated()));
        assertThat(rec.get("logId").asString()).startsWith("SCRUB-");
        send("/api/v1/research-ctms/scrubbing-logs", log.replace("clinical_medicine_research", "nope"), null).andExpect(status().isBadRequest());
        send("/api/v1/research-ctms/scrubbing-logs", log.replace("\"recordCount\":5,", ""), null).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/research-ctms/scrubbing-logs?category=clinical_medicine_research")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/research-ctms/scrubbing-logs?category=bogus")).andExpect(status().isBadRequest());

        String pl = "{\"name\":\"HTTP pipe\",\"presetOrigin\":\"custom\",\"pseudonymSalt\":\"topsecret\",\"pseudonymPrefix\":\"PT\",\"ageStrategy\":\"suppress_age\",\"temporalStrategy\":\"year_only\",\"geoStrategy\":\"country_only\","
                + "\"standardRules\":{\"scrubNames\":true,\"scrubPhones\":true,\"scrubEmails\":true,\"scrubDates\":true,\"scrubNationalIds\":true,\"scrubLocations\":true,\"clampOver89\":true},"
                + "\"customRules\":[{\"name\":\"R\",\"ruleType\":\"regex\",\"pattern\":\"x+\",\"replacement\":\"[X]\",\"scope\":\"all\"}]}";
        var made = send("/api/v1/research-ctms/pipelines", pl, "h6").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(made).doesNotContain("topsecret");
        String id = JSON.readTree(made).get("id").asString();
        send("/api/v1/research-ctms/pipelines", pl.replace("\"x+\"", "\"(\""), "h7").andExpect(status().isBadRequest());
        send("/api/v1/research-ctms/pipelines", pl.replace("HTTP pipe", "Other"), null).andExpect(status().isBadRequest());                      // key required
        mvc.perform(get("/api/v1/research-ctms/pipelines")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/research-ctms/pipelines/" + id)).andExpect(status().isOk());
        send("/api/v1/research-ctms/pipelines/" + id + "/retirement", "{}", null).andExpect(status().isOk());
        send("/api/v1/research-ctms/pipelines/" + id + "/retirement", "{}", null).andExpect(status().isBadRequest());
        as("ten_r39", "patient");
        mvc.perform(get("/api/v1/research-ctms/licensing-agreements")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/research-ctms/pipelines")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/research-ctms/scrubbing-logs")).andExpect(status().isForbidden());
    }

    // ---- Codex regressions -------------------------------------------------------------------------------------------------
    @Test
    void pipelineIdempotencyFingerprintCoversEveryPersistedField() {
        var a = admin("ten_r13");
        var base = pipe("Fingerprint", Origin.CUSTOM, "salt", null);
        var p = svc.savePipeline(a, base, "fp1");
        assertThat(svc.savePipeline(a, base, "fp1").id()).isEqualTo(p.id());
        var variants = List.of(
                new PipelineInput(base.name(), "other description", base.origin(), base.pseudonymSalt(), base.pseudonymPrefix(), base.age(), base.temporal(), base.geo(), base.standardRules(), null),
                new PipelineInput(base.name(), base.description(), base.origin(), base.pseudonymSalt(), "XX", base.age(), base.temporal(), base.geo(), base.standardRules(), null),
                new PipelineInput(base.name(), base.description(), base.origin(), base.pseudonymSalt(), base.pseudonymPrefix(), Age.SUPPRESS_AGE, base.temporal(), base.geo(), base.standardRules(), null),
                new PipelineInput(base.name(), base.description(), base.origin(), base.pseudonymSalt(), base.pseudonymPrefix(), base.age(), Temporal.YEAR_ONLY, base.geo(), base.standardRules(), null),
                new PipelineInput(base.name(), base.description(), base.origin(), base.pseudonymSalt(), base.pseudonymPrefix(), base.age(), base.temporal(), Geo.COUNTRY_ONLY, base.standardRules(), null),
                new PipelineInput(base.name(), base.description(), base.origin(), base.pseudonymSalt(), base.pseudonymPrefix(), base.age(), base.temporal(), base.geo(), new StandardRules(false, true, true, true, true, true, true), null));
        for (var v : variants) assertThat(fail(() -> svc.savePipeline(a, v, "fp1")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
    }

    @Test
    void ledgerReplayIsLookedUpByIdEvenBeyondTheFirstPageAndFacilityIsCheckedBeforeReplay() {
        var a = admin("ten_r14");
        active(a, "f1", 500, "lr1");
        svc.accrueRecords(a, "f1", 1_000_000);
        var first = svc.cashPayout(a, "f1", 10, "momo", "237600001234", "first");
        for (int i = 0; i < 205; i++) svc.cashPayout(a, "f1", 1, "momo", "237600001234", "bulk" + i);           // pushes the first entry off a 200-row first page
        assertThat(svc.cashPayout(a, "f1", 10, "momo", "237600001234", "first").id()).isEqualTo(first.id());
        var claim = svc.claimInKind(a, "f1", "prod-med-act", 1, "claim-first");
        for (int i = 0; i < 205; i++) svc.cashPayout(a, "f1", 1, "momo", "237600001234", "more" + i);
        assertThat(svc.claimInKind(a, "f1", "prod-med-act", 1, "claim-first").id()).isEqualTo(claim.id());
        // an actor without the facility cannot learn about (or replay) another facility's entry through the shared key
        var f2 = ctx("ten_r14", "admin", Set.of("f2"));
        assertThat(fail(() -> svc.cashPayout(f2, "f1", 10, "momo", "237600001234", "first")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> svc.claimInKind(f2, "f1", "prod-med-act", 1, "claim-first")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }
}
