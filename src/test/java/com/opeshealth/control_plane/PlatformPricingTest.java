package com.opeshealth.control_plane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.control_plane.api.ControlPlaneController;
import com.opeshealth.control_plane.api.ControlPlaneProblemAdvice;
import com.opeshealth.control_plane.api.PlatformPricingController;
import com.opeshealth.control_plane.application.ControlPlaneException;
import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.ControlPlaneService;
import com.opeshealth.control_plane.application.ControlPlaneService.*;
import com.opeshealth.control_plane.application.PlatformChargeEngine;
import com.opeshealth.control_plane.application.PlatformPricingService;
import com.opeshealth.control_plane.application.PlatformPricingService.*;
import com.opeshealth.control_plane.domain.ControlPlane.ImpersonationPolicy;
import com.opeshealth.control_plane.infrastructure.JdbcControlPlaneRepository;
import com.opeshealth.control_plane.infrastructure.JdbcPlatformPricingRepository;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.infrastructure.JdbcAuditRepository;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * D850-D869 on real PostgreSQL as the NOBYPASSRLS app role: the platform price catalogue, per-tenant overrides, assigned items, readiness, CSV dry run / apply, and the invoice
 * preview that reads these prices. Every amount below is a SYNTHETIC test value; nothing here is a shipped default (the migration seeds no price at all).
 */
class PlatformPricingTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static ControlPlaneService cpSvc;
    private static PlatformPricingService svc;
    private static AuditService audit;
    private static MockMvc mvc;
    private static final AtomicReference<Instant> NOW = new AtomicReference<>(Instant.parse("2030-06-10T08:00:00Z"));
    private static final Clock CLOCK = new Clock() {
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId z) { return this; }
        @Override public Instant instant() { return NOW.get(); }
    };
    private static final String PLAN = "standard-clinic-tier";
    private static int seq = 0;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PlatformPricingTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE pp_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_cp', 'Control plane home'), ('ten_noflag', 'No platform flag')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_cp', 'api.platform_admin', true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("pp_login", "postgres"), "pp_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        audit = new AuditService(tx, new JdbcAuditRepository(app), CLOCK);
        var cpRepo = new JdbcControlPlaneRepository(app);
        var prRepo = new JdbcPlatformPricingRepository(app);
        var engine = new PlatformChargeEngine(cpRepo, prRepo, CLOCK);
        cpSvc = new ControlPlaneService(tx, cpRepo, audit, CLOCK, ImpersonationPolicy.PLACEHOLDER, engine);
        svc = new PlatformPricingService(tx, cpRepo, prRepo, engine, audit);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        mvc = MockMvcBuilders.standaloneSetup(new ControlPlaneController(cpSvc, flags), new PlatformPricingController(svc, flags)).setControllerAdvice(new ControlPlaneProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @BeforeEach
    void reset() {
        NOW.set(Instant.parse("2030-06-10T08:00:00Z"));
        for (String t : new String[] {"cp_tenant_item", "cp_tenant_price_override", "cp_price_item"}) owner.update("delete from platform." + t);
        owner.update("delete from platform.api_usage_events");
        owner.update("delete from platform.outbox_events");
        owner.update("update platform.cp_plan_entitlements set api_modules = '{}'");
        owner.update("update platform.cp_pricing_settings set min_monthly_fee_xaf = 5000, max_monthly_fee_xaf = 55000, quarterly_discount_pct = 0, annual_discount_pct = 0, trial_months = 3");
    }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext platform() { return new TenantContext("ten_cp", Set.of("*"), "u-platform", Set.of("platform_admin"), true); }
    private static TenantContext other(String role) { return new TenantContext("ten_cp", Set.of("*"), "u-" + role, Set.of(role), true); }

    private static ControlPlaneException fail(Runnable r) {
        try { r.run(); } catch (ControlPlaneException e) { return e; }
        throw new AssertionError("expected ControlPlaneException");
    }

    private static String tenant(long fee) {
        String id = "ten_pp" + (seq++);
        cpSvc.provision(platform(), new ProvisionInput(id, "Hospital " + id, true, "main", null, "District Hospital", null, "MIN-" + id, "District Hospital", "Centre", "Mfoundi", "Rue 1",
                "Dr Synthetic", "director@example.invalid", "+237600000000", "admin@example.invalid", "Synthetic Admin", 40, List.of(), PLAN, "active", fee, "monthly"));
        return id;
    }

    private static PriceInput price(String kind, String code, String unit, long amount, String from) { return new PriceInput(null, kind, code, unit, amount, "XAF", from, null, null); }

    private static PriceInput ov(String kind, String code, String unit, long amount, String from) { return new PriceInput(null, kind, code, unit, amount, "XAF", from, null, "negotiated with the clinic"); }

    // ---- role before body, flag, RLS ------------------------------------------------------------------------------------------
    @Test
    void everyNonPlatformAdminRoleIsRefusedBeforeAnyBodyOrIdIsLooked() throws Exception {
        String t = tenant(10_000);
        for (String role : List.of("admin", "clinician", "saas_admin", "cashier", "pharmacist", "patient")) {
            TenantContext who = other(role);
            assertThat(fail(() -> svc.catalogue(who, "bogus-kind", "not-a-date")).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.history(who, null, null)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.addPrice(who, null)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.addPrice(who, price("module", "m1", "per_month", 1, "2030-01-01"))).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.overrides(who, "not a tenant id!")).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.addOverride(who, t, null)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.items(who, "not a tenant id!")).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.addItem(who, t, null)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.readiness(who)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.exportCsv(who)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.importCsv(who, null, true)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            // over HTTP: an empty body, a body full of invalid values and a bad id all see 403, never 400/404
            TenantContextHolder.set(who);
            mvc.perform(post("/api/v1/platform/control-plane/price-catalogue/items")).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/platform/control-plane/price-catalogue/items").contentType(MediaType.APPLICATION_JSON).content("{\"kind\":\"zzz\",\"amount\":-5}")).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/platform/control-plane/price-catalogue/import").contentType(MediaType.APPLICATION_JSON).content("{\"dryRun\":true}")).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/platform/control-plane/tenants/BAD%20ID/price-overrides")).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/platform/control-plane/tenants/BAD%20ID/items")).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/platform/control-plane/price-catalogue/history")).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/platform/control-plane/price-catalogue?kind=zzz")).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/platform/control-plane/price-catalogue/export")).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/platform/control-plane/price-readiness")).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/platform/control-plane/tenants/" + t + "/price-overrides")).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/platform/control-plane/tenants/" + t + "/items")).andExpect(status().isForbidden());
            TenantContextHolder.clear();
        }
        assertThat(owner.queryForObject("select count(*) from platform.cp_price_item", Integer.class)).isZero();
    }

    @Test
    void aTenantWithoutTheControlPlaneFlagSeesNotFound() throws Exception {
        TenantContextHolder.set(new TenantContext("ten_noflag", Set.of("*"), "u-p", Set.of("platform_admin"), true));
        mvc.perform(get("/api/v1/platform/control-plane/price-readiness")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/platform/control-plane/price-catalogue")).andExpect(status().isNotFound());
    }

    @Test
    void theCatalogueTablesAreUnreachableForTheApplicationRoleAndInsertOnlyForThePlatformRole() {
        svc.addPrice(platform(), price("module", "m1", "per_month", 100, "2030-01-01"));
        for (String t : new String[] {"cp_price_item", "cp_tenant_price_override", "cp_tenant_item"}) {
            assertThatThrownBy(() -> app.queryForList("select * from platform." + t)).rootCause().hasMessageContaining("permission denied");
        }
        assertThatThrownBy(() -> app.update("insert into platform.cp_price_item (kind, code, unit, amount, currency, effective_from, active, created_by) values ('module', 'x', 'per_month', 1, 'XAF', date '2030-01-01', true, 'x')"))
                .rootCause().hasMessageContaining("permission denied");
        // a call without a verified platform actor fails closed
        assertThatThrownBy(() -> app.queryForList("select * from platform.cp_list_price_items()")).rootCause().hasMessageContaining("without a verified platform actor");
        // the platform role itself has no UPDATE and no DELETE on any of the three tables
        for (String t : new String[] {"cp_price_item", "cp_tenant_price_override", "cp_tenant_item"}) {
            assertThat(owner.queryForObject("select has_table_privilege('opes_platform_admin', 'platform." + t + "', 'UPDATE') or has_table_privilege('opes_platform_admin', 'platform." + t + "', 'DELETE')", Boolean.class)).isFalse();
        }
        // the migration ships NO price
        assertThat(owner.queryForObject("select count(*) from platform.cp_price_item where created_by like 'migration%'", Integer.class)).isZero();
    }

    // ---- catalogue: effective dates, insert-only, audit ---------------------------------------------------------------------------
    @Test
    void effectiveDateSelectionHistoryAndInsertOnlyConflict() {
        svc.addPrice(platform(), price("module", "m1", "per_month", 1_000, "2030-01-01"));
        svc.addPrice(platform(), price("module", "m1", "per_month", 1_500, "2030-09-01"));
        assertThat(fail(() -> svc.addPrice(platform(), price("module", "m1", "per_month", 2_000, "2030-09-01"))).kind()).isEqualTo(Kind.CONFLICT);
        var now = svc.catalogue(platform(), null, null);
        assertThat(now.asOf().toString()).isEqualTo("2030-06-10");
        assertThat(now.items()).singleElement().satisfies(i -> {
            assertThat(i.amount()).isEqualTo(1_000L);
            assertThat(i.state()).isEqualTo("in_force");
            assertThat(i.nextChangeFrom().toString()).isEqualTo("2030-09-01");
        });
        assertThat(svc.catalogue(platform(), "module", "2030-10-01").items().get(0).amount()).isEqualTo(1_500L);
        assertThat(svc.catalogue(platform(), null, "2029-01-01").items().get(0).state()).isEqualTo("scheduled");
        assertThat(svc.catalogue(platform(), "addon", null).items()).isEmpty();
        assertThat(svc.history(platform(), "module", "m1")).extracting(PriceVersion::amount).containsExactly(1_000L, 1_500L);
        // withdrawing is a new version, not a delete
        svc.addPrice(platform(), new PriceInput(null, "module", "m1", "per_month", 0L, "XAF", "2030-12-01", false, null));
        assertThat(svc.catalogue(platform(), null, "2031-01-01").items().get(0).state()).isEqualTo("withdrawn");
        assertThat(svc.history(platform(), "module", "m1")).hasSize(3);
        assertThat(fail(() -> svc.addPrice(platform(), new PriceInput(null, "module", "m1", "per_month", null, "XAF", "2030-01-01", null, null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.addPrice(platform(), new PriceInput(null, "module", "m1", "per_month", 5L, "XAF", "01/01/2030", null, null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.addPrice(platform(), new PriceInput("ten_x", "module", "m1", "per_month", 5L, "XAF", "2030-01-01", null, null))).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void everyChangeIsAuditedOnThePlatformChain() {
        svc.addPrice(platform(), price("support", "gold", "per_month", 7_000, "2030-01-01"));
        String t = tenant(10_000);
        svc.addOverride(platform(), t, ov("support", "gold", "per_month", 3_000, "2030-01-01"));
        svc.addItem(platform(), t, new ItemInput("support", "gold", 1L, "2030-01-01", null));
        var entries = audit.list(other("saas_admin"), Chain.PLATFORM, "CONFIG_UPDATED", null, null, null, null, 50).items();
        assertThat(entries).extracting(e -> e.details()).anyMatch(d -> d.contains("Platform price support/gold 7000 XAF per_month effective 2030-01-01"))
                .anyMatch(d -> d.contains("Platform price override support/gold 3000 XAF per_month effective 2030-01-01 for tenant " + t))
                .anyMatch(d -> d.contains("Tenant " + t + " item support/gold quantity 1"));
    }

    // ---- invoice preview: reads the catalogue, override beats it, unpriced is flagged -----------------------------------------------
    @Test
    void invoicePreviewIsPricedOnlyFromTheCatalogueAndAnUnpricedItemIsFlaggedNeverDefaulted() {
        String t = tenant(10_000);
        svc.addItem(platform(), t, new ItemInput("addon", "extra-reports", 1L, "2030-01-01", null));
        svc.addItem(platform(), t, new ItemInput("storage", "gb", 10L, "2030-01-01", null));
        svc.addPrice(platform(), price("storage", "gb", "per_month", 200, "2030-01-01"));
        var p = cpSvc.invoicePreview(platform(), t, null);
        assertThat(p.invoice().amountDueXaf()).isEqualTo(10_000L);
        assertThat(p.charges().chargesXaf()).isEqualTo(2_000L);
        assertThat(p.charges().unpriced()).containsExactly("addon/extra-reports");
        assertThat(p.charges().complete()).isFalse();
        assertThat(p.charges().totalDueXaf()).isEqualTo(12_000L);   // the unpriced add-on adds nothing: it is not guessed
        assertThat(p.note()).contains("INCOMPLETE");
        assertThat(p.charges().lines()).filteredOn(l -> l.unpriced()).singleElement().satisfies(l -> {
            assertThat(l.amount()).isNull();
            assertThat(l.reason()).isEqualTo("NO_PRICE");
        });
        assertThat(p.charges().taxConfigured()).isFalse();
        // once the owner prices it the preview becomes complete
        svc.addPrice(platform(), price("addon", "extra-reports", "per_month", 500, "2030-06-01"));
        var q = cpSvc.invoicePreview(platform(), t, null);
        assertThat(q.charges().complete()).isTrue();
        assertThat(q.charges().totalDueXaf()).isEqualTo(12_500L);
        // a price that starts later is not used yet
        svc.addPrice(platform(), price("addon", "extra-reports", "per_month", 900, "2030-07-01"));
        assertThat(cpSvc.invoicePreview(platform(), t, null).charges().totalDueXaf()).isEqualTo(12_500L);
        NOW.set(Instant.parse("2030-07-02T08:00:00Z"));
        assertThat(cpSvc.invoicePreview(platform(), t, null).charges().totalDueXaf()).isEqualTo(12_900L);
    }

    @Test
    void planModulesDiscountsTaxAndMeteredUsageAreAllPricedFromData() throws Exception {
        String t = tenant(10_000);
        cpSvc.setPlanEntitlements(platform(), PLAN, new EntitlementInput(null, null, null, List.of("patient_access")));
        owner.update("update platform.cp_pricing_settings set quarterly_discount_pct = 10");
        owner.update("insert into platform.outbox_events (event_id, tenant_id, aggregate_type, aggregate_id, event_type, payload, occurred_at) select gen_random_uuid(), ?, 'patient', 'p' || g, 'clinical_records.entry.created', '{}', timestamptz '2030-06-05T08:00:00Z' from generate_series(1, 2500) g", t);
        svc.addPrice(platform(), price("module", "patient_access", "per_month", 1_000, "2030-01-01"));
        svc.addPrice(platform(), price("api_metering", "domain_events.clinical_records", "per_1000", 30, "2030-01-01"));
        svc.addPrice(platform(), new PriceInput(null, "discount", "volume", "percent_bp", 500L, "XAF", "2030-01-01", null, null));
        svc.addPrice(platform(), new PriceInput(null, "tax", "platform_tax", "percent_bp", 1_925L, "XAF", "2030-01-01", null, null));
        svc.addItem(platform(), t, new ItemInput("discount", "volume", 1L, "2030-01-01", null));
        var p = cpSvc.invoicePreview(platform(), t, "quarterly");
        // plan 30000 - 10% = 27000; module 3000; metering floor(30 * 2500 / 1000) = 75; cycle discount 10% of 3000 = 300
        assertThat(p.charges().chargesXaf()).isEqualTo(3_075L);
        assertThat(p.charges().cycleDiscountXaf()).isEqualTo(300L);
        long net = 27_000 + 3_075 - 300;
        assertThat(p.charges().extraDiscountXaf()).isEqualTo(net * 500 / 10_000);
        assertThat(p.charges().taxXaf()).isEqualTo((net - net * 500 / 10_000) * 1_925 / 10_000);
        assertThat(p.charges().taxConfigured()).isTrue();
        assertThat(p.charges().complete()).isTrue();
    }

    @Test
    void aPerTenantOverrideBeatsTheCatalogueAndTwoTenantsGetDifferentInvoiceTotals() throws Exception {
        String a = tenant(10_000), b = tenant(10_000);
        svc.addPrice(platform(), price("addon", "telemedicine", "per_month", 5_000, "2030-01-01"));
        svc.addPrice(platform(), new PriceInput(null, "tax", "platform_tax", "percent_bp", 1_000L, "XAF", "2030-01-01", null, null));
        for (String t : List.of(a, b)) svc.addItem(platform(), t, new ItemInput("addon", "telemedicine", 1L, "2030-01-01", null));
        // before any override both tenants are billed the same
        long same = cpSvc.invoicePreview(platform(), a, null).charges().totalDueXaf();
        assertThat(cpSvc.invoicePreview(platform(), b, null).charges().totalDueXaf()).isEqualTo(same);
        assertThat(same).isEqualTo((10_000 + 5_000) * 11 / 10);
        // clinic A gets a custom price for the add-on, a custom plan fee, and is exempt from the tax
        svc.addOverride(platform(), a, ov("addon", "telemedicine", "per_month", 2_000, "2030-01-01"));
        svc.addOverride(platform(), a, ov("plan", PLAN, "per_month", 8_000, "2030-01-01"));
        svc.addOverride(platform(), a, new PriceInput(null, "tax", "platform_tax", "percent_bp", 0L, "XAF", "2030-01-01", null, "tax-exempt NGO clinic"));
        var pa = cpSvc.invoicePreview(platform(), a, null);
        var pb = cpSvc.invoicePreview(platform(), b, null);
        assertThat(pa.invoice().monthlyFeeXaf()).isEqualTo(8_000L);
        assertThat(pa.charges().lines()).filteredOn(l -> l.code().equals("telemedicine")).singleElement().satisfies(l -> {
            assertThat(l.amount()).isEqualTo(2_000L);
            assertThat(l.source()).isEqualTo("override");
        });
        assertThat(pa.charges().totalDueXaf()).isEqualTo(8_000 + 2_000);
        assertThat(pb.charges().totalDueXaf()).isEqualTo(same);
        assertThat(pa.charges().totalDueXaf()).isNotEqualTo(pb.charges().totalDueXaf());
        // the override is visible only to platform_admin: the other tenant's overrides list is empty
        assertThat(svc.overrides(platform(), b)).isEmpty();
        assertThat(svc.overrides(platform(), a)).hasSize(3);
        // withdrawing the override from a later date hands the item back to the catalogue price
        svc.addOverride(platform(), a, new PriceInput(null, "addon", "telemedicine", "per_month", 0L, "XAF", "2030-08-01", false, "contract ended"));
        NOW.set(Instant.parse("2030-08-02T08:00:00Z"));
        assertThat(cpSvc.invoicePreview(platform(), a, null).charges().lines()).filteredOn(l -> l.code().equals("telemedicine")).singleElement().satisfies(l -> {
            assertThat(l.amount()).isEqualTo(5_000L);
            assertThat(l.source()).isEqualTo("catalogue");
        });
        assertThat(fail(() -> svc.addOverride(platform(), "ten_missing", ov("addon", "telemedicine", "per_month", 1, "2030-01-01"))).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.addOverride(platform(), a, new PriceInput(null, "addon", "x", "per_month", 1L, "XAF", "2030-01-01", null, null))).kind()).isEqualTo(Kind.INVALID);   // no reason given
        assertThat(fail(() -> svc.addOverride(platform(), a, ov("addon", "telemedicine", "per_month", 9, "2030-01-01"))).kind()).isEqualTo(Kind.CONFLICT);
    }

    @Test
    void thePlatformPriceIsNotLimitedToTheDefaultBand() {
        String t = tenant(10_000);
        svc.addPrice(platform(), price("licence", "enterprise", "per_month", 900_000, "2030-01-01"));
        svc.addItem(platform(), t, new ItemInput("licence", "enterprise", 1L, "2030-01-01", null));
        assertThat(cpSvc.invoicePreview(platform(), t, null).charges().totalDueXaf()).isEqualTo(910_000L);
    }

    // ---- readiness -----------------------------------------------------------------------------------------------------------------
    @Test
    void readinessListsEveryUsedOrMeteredItemWithNoPriceAndOverridesCoverOnlyTheirTenant() throws Exception {
        String a = tenant(10_000), b = tenant(10_000);
        cpSvc.setPlanEntitlements(platform(), PLAN, new EntitlementInput(null, null, null, List.of("patient_access")));
        svc.addItem(platform(), a, new ItemInput("support", "gold", 1L, "2030-01-01", null));
        svc.addItem(platform(), b, new ItemInput("support", "gold", 1L, "2030-01-01", null));
        svc.addItem(platform(), b, new ItemInput("messaging", "sms", 500L, "2030-01-01", null));
        owner.update("insert into platform.outbox_events (event_id, tenant_id, aggregate_type, aggregate_id, event_type, payload, occurred_at) values (gen_random_uuid(), ?, 'patient', 'p1', 'patient_access.patient.registered', '{}', timestamptz '2030-06-02T08:00:00Z')", a);
        var r = svc.readiness(platform());
        assertThat(r.ready()).isFalse();
        assertThat(r.gaps()).extracting(g -> g.kind() + "/" + g.code()).contains("module/patient_access", "support/gold", "messaging/sms", "api_metering/domain_events.patient_access");
        assertThat(r.gaps()).filteredOn(g -> g.code().equals("gold")).singleElement().satisfies(g -> {
            assertThat(g.reason()).isEqualTo("NO_PRICE");
            assertThat(g.tenantsAffected()).isEqualTo(2);
        });
        // an override prices the item for tenant A only; B is still listed
        svc.addOverride(platform(), a, ov("support", "gold", "per_month", 1_000, "2030-01-01"));
        assertThat(svc.readiness(platform()).gaps()).filteredOn(g -> g.code().equals("gold")).singleElement().satisfies(g -> assertThat(g.tenantIds()).containsExactly(b));
        // the catalogue price clears the rest; a withdrawn item is reported as WITHDRAWN
        svc.addPrice(platform(), price("support", "gold", "per_month", 2_000, "2030-01-01"));
        svc.addPrice(platform(), price("messaging", "sms", "per_unit", 7, "2030-01-01"));
        svc.addPrice(platform(), price("module", "patient_access", "per_month", 0, "2030-01-01"));   // 0 = explicitly included in the plan fee
        svc.addPrice(platform(), price("api_metering", "domain_events.patient_access", "per_1000", 10, "2030-01-01"));
        svc.addPrice(platform(), new PriceInput(null, "messaging", "sms", "per_unit", 0L, "XAF", "2030-06-01", false, null));
        var after = svc.readiness(platform());
        assertThat(after.gaps()).singleElement().satisfies(g -> {
            assertThat(g.code()).isEqualTo("sms");
            assertThat(g.reason()).isEqualTo("WITHDRAWN");
        });
        assertThat(after.taxConfigured()).isFalse();
        svc.addPrice(platform(), price("messaging", "sms", "per_unit", 8, "2030-06-05"));
        assertThat(svc.readiness(platform()).ready()).isTrue();
        // a currency other than the invoice currency is flagged, not silently mixed
        svc.addPrice(platform(), new PriceInput(null, "support", "gold", "per_month", 40L, "USD", "2030-06-06", null, null));
        assertThat(svc.readiness(platform()).gaps()).filteredOn(g -> g.code().equals("gold")).singleElement().satisfies(g -> assertThat(g.reason()).isEqualTo("CURRENCY_MISMATCH"));
    }

    // ---- CSV ---------------------------------------------------------------------------------------------------------------------------
    @Test
    void csvDryRunThenApplyIsAllOrNothingIdempotentAndAudited() {
        String t = tenant(10_000);
        String header = "tenantId,kind,code,unit,amount,currency,effectiveFrom,active,note\r\n";
        String good = header + ",module,m1,per_month,1000,XAF,2030-01-01,true,\r\n" + ",addon,a1,per_month,500,XAF,2030-01-01,,first price\r\n" + t + ",addon,a1,per_month,300,XAF,2030-01-01,true,negotiated\r\n";
        var dry = svc.importCsv(platform(), good, true);
        assertThat(dry.dryRun()).isTrue();
        assertThat(dry.applied()).isFalse();
        assertThat(dry.created()).isEqualTo(3);
        assertThat(dry.rejected()).isZero();
        assertThat(owner.queryForObject("select count(*) from platform.cp_price_item", Integer.class)).isZero();   // a dry run writes nothing
        int auditBefore = owner.queryForObject("select count(*) from governance.audit_entry where action = 'CONFIG_UPDATED'", Integer.class);
        // all or nothing: one bad row among good ones writes nothing and says why, per row
        String bad = good + ",module,m2,per_month,12.5,XAF,2030-01-01,,\r\n" + ",module,m3,per_month,5,,2030-01-01,,\r\n" + "ten_nope,addon,a9,per_month,5,XAF,2030-01-01,,reason\r\n" + ",bogus,m4,per_month,5,XAF,2030-01-01,,\r\n";
        var rejected = svc.importCsv(platform(), bad, false);
        assertThat(rejected.applied()).isFalse();
        assertThat(rejected.rejected()).isEqualTo(4);
        assertThat(rejected.rejects()).extracting(x -> x.row()).containsExactly(4, 5, 6, 7);
        assertThat(rejected.rejects().get(0).reason()).contains("whole number");
        assertThat(rejected.rejects().get(1).reason()).contains("currency");
        assertThat(rejected.rejects().get(2).reason()).contains("unknown tenant");
        assertThat(rejected.rejects().get(3).reason()).contains("kind");
        assertThat(owner.queryForObject("select count(*) from platform.cp_price_item", Integer.class)).isZero();
        assertThat(owner.queryForObject("select count(*) from governance.audit_entry where action = 'CONFIG_UPDATED'", Integer.class)).isEqualTo(auditBefore);
        // apply
        var applied = svc.importCsv(platform(), good, false);
        assertThat(applied.applied()).isTrue();
        assertThat(applied.created()).isEqualTo(3);
        assertThat(owner.queryForObject("select count(*) from platform.cp_price_item", Integer.class)).isEqualTo(2);
        assertThat(owner.queryForObject("select count(*) from platform.cp_tenant_price_override", Integer.class)).isEqualTo(1);
        assertThat(owner.queryForObject("select count(*) from governance.audit_entry where action = 'CONFIG_UPDATED'", Integer.class)).isGreaterThanOrEqualTo(auditBefore + 3);
        // idempotent: the same file again creates nothing
        var again = svc.importCsv(platform(), good, false);
        assertThat(again.created()).isZero();
        assertThat(again.unchanged()).isEqualTo(3);
        assertThat(owner.queryForObject("select count(*) from platform.cp_price_item", Integer.class)).isEqualTo(2);
        // a different value for an existing effective date is rejected (insert-only); a later date is accepted
        var clash = svc.importCsv(platform(), header + ",module,m1,per_month,2000,XAF,2030-01-01,,\r\n", true);
        assertThat(clash.rejects()).singleElement().satisfies(x -> assertThat(x.reason()).contains("insert-only"));
        assertThat(svc.importCsv(platform(), header + ",module,m1,per_month,2000,XAF,2031-01-01,,\r\n", false).created()).isEqualTo(1);
        // the same item twice with different values inside one file
        assertThat(svc.importCsv(platform(), header + ",module,m9,per_month,1,XAF,2030-01-01,,\r\n,module,m9,per_month,2,XAF,2030-01-01,,\r\n", true).rejected()).isEqualTo(1);
        assertThat(fail(() -> svc.importCsv(platform(), "kind,code\r\nmodule,m1", true)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.importCsv(platform(), "", true)).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void exportRoundTripsThroughImportWithNothingNewAndPricesAreWholeNumbers() {
        String t = tenant(10_000);
        svc.addPrice(platform(), price("module", "m1", "per_month", 1_000, "2030-01-01"));
        svc.addPrice(platform(), new PriceInput(null, "tax", "platform_tax", "percent_bp", 1_925L, "XAF", "2030-01-01", null, "VAT, per the finance office"));
        svc.addOverride(platform(), t, ov("module", "m1", "per_month", 700, "2030-01-01"));
        String csv = svc.exportCsv(platform());
        assertThat(csv).startsWith("tenantId,kind,code,unit,amount,currency,effectiveFrom,active,note");
        assertThat(csv).contains("1925").contains(t);
        var r = svc.importCsv(platform(), csv, false);
        assertThat(r.created()).isZero();
        assertThat(r.unchanged()).isEqualTo(3);
        assertThat(r.rejected()).isZero();
    }

    @Test
    void importAndExportOverHttpReturnTheDocumentedShapes() throws Exception {
        TenantContextHolder.set(platform());
        String body = "{\"csv\":\"tenantId,kind,code,unit,amount,currency,effectiveFrom,active,note\\n,module,m1,per_month,1000,XAF,2030-01-01,,\",\"dryRun\":true}";
        mvc.perform(post("/api/v1/platform/control-plane/price-catalogue/import").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.dryRun").value(true)).andExpect(jsonPath("$.applied").value(false)).andExpect(jsonPath("$.created").value(1)).andExpect(jsonPath("$.rejects").isArray());
        mvc.perform(post("/api/v1/platform/control-plane/price-catalogue/items").contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"module\",\"code\":\"m1\",\"unit\":\"per_month\",\"amount\":1000,\"currency\":\"XAF\",\"effectiveFrom\":\"2030-01-01\"}")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("module")).andExpect(jsonPath("$.amount").value(1000)).andExpect(jsonPath("$.tenantId").doesNotExist());
        mvc.perform(get("/api/v1/platform/control-plane/price-catalogue?kind=module")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].state").value("in_force"));
        mvc.perform(get("/api/v1/platform/control-plane/price-readiness")).andExpect(status().isOk()).andExpect(jsonPath("$.ready").value(true));
        mvc.perform(get("/api/v1/platform/control-plane/price-catalogue/export")).andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("text/csv"));
        mvc.perform(post("/api/v1/platform/control-plane/price-catalogue/items").contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"module\",\"code\":\"m1\",\"unit\":\"per_month\",\"amount\":2000,\"currency\":\"XAF\",\"effectiveFrom\":\"2030-01-01\"}")).andExpect(status().isConflict());
    }
}
