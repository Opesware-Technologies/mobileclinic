package com.opeshealth.control_plane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.control_plane.api.ControlPlaneController;
import com.opeshealth.control_plane.api.ControlPlaneProblemAdvice;
import com.opeshealth.control_plane.application.ControlPlaneException;
import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.ControlPlaneRepository.PlanDetail;
import com.opeshealth.control_plane.application.ControlPlaneService;
import com.opeshealth.control_plane.application.ControlPlaneService.*;
import com.opeshealth.control_plane.domain.ControlPlane.BillingCycle;
import com.opeshealth.control_plane.domain.ControlPlane.ImpersonationPolicy;
import com.opeshealth.control_plane.domain.Pricing;
import com.opeshealth.control_plane.infrastructure.JdbcControlPlaneRepository;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.infrastructure.JdbcAuditRepository;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.inpatient_acute.domain.Inpatient.WardCategory;
import com.opeshealth.inpatient_acute.infrastructure.JdbcInpatientRepository;
import com.opeshealth.platform.api.ProblemAdvice;
import com.opeshealth.platform.application.EntitlementExceededException;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.UserMembershipService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcEntitlementLimits;
import com.opeshealth.platform.infrastructure.persistence.JdbcRoleRepository;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.JdbcUserMembershipRepository;
import com.opeshealth.platform.infrastructure.persistence.LoggingClaimsPublisher;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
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

/** D360-D369: configurable pricing on real PostgreSQL as the NOBYPASSRLS app role. All plan numbers below are synthetic test values, never shipped defaults. */
class PricingConfigTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RlsTenantScopedTransactions tx;
    private static ControlPlaneService svc;
    private static AuditService audit;
    private static MockMvc mvc;
    private static final AtomicReference<Instant> NOW = new AtomicReference<>(Instant.parse("2030-06-01T08:00:00Z"));
    private static final Clock CLOCK = new Clock() {
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId z) { return this; }
        @Override public Instant instant() { return NOW.get(); }
    };
    private static final String DEFAULTS = "update platform.cp_pricing_settings set min_monthly_fee_xaf = 5000, max_monthly_fee_xaf = 55000, quarterly_discount_pct = 0, annual_discount_pct = 0, trial_months = 3";
    private static int seq = 0;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PricingConfigTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        // the migrated SHIPPED defaults, read before any test changes them
        shipped = owner.queryForMap("select * from platform.cp_pricing_settings");
        shippedEntitlements = owner.queryForList("select * from platform.cp_plan_entitlements order by plan_id");
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE pr_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_cp', 'Control plane home'), ('ten_bare', 'No subscription')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_cp', 'api.platform_admin', true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("pr_login", "postgres"), "pr_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        audit = new AuditService(tx, new JdbcAuditRepository(app), CLOCK);
        svc = new ControlPlaneService(tx, new JdbcControlPlaneRepository(app), audit, CLOCK, ImpersonationPolicy.PLACEHOLDER);
        approvals = new com.opeshealth.control_plane.application.PlatformApprovalService(tx, new JdbcControlPlaneRepository(app), new com.opeshealth.control_plane.infrastructure.JdbcPlatformPricingRepository(app), audit);
        mvc = MockMvcBuilders.standaloneSetup(new ControlPlaneController(svc, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new ControlPlaneProblemAdvice()).build();
    }

    private static java.util.Map<String, Object> shipped;
    private static List<java.util.Map<String, Object>> shippedEntitlements;

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @BeforeEach
    void reset() {
        owner.update(DEFAULTS);
        owner.update("update platform.cp_plan_entitlements set max_beds = null, max_active_staff_users = null, max_facilities = null, api_modules = '{}'");
        NOW.set(Instant.parse("2030-06-01T08:00:00Z"));
    }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static com.opeshealth.control_plane.application.PlatformApprovalService approvals;
    private static TenantContext checker() { return new TenantContext("ten_cp", Set.of("*"), "u-checker", Set.of("platform_admin"), true); }

    /** D1100: a plan fee is PROPOSED, then approved by a DIFFERENT platform admin; returns the fee now stored. */
    private static Long setFee(String plan, long fee) {
        var c = svc.setPlanFee(platform(), plan, fee);
        approvals.approve(checker(), c.id(), null);
        return owner.queryForObject("select monthly_fee_xaf from platform.cp_plans where plan_id = ?", Long.class, plan);
    }

    private static TenantContext platform() { return new TenantContext("ten_cp", Set.of("*"), "u-platform", Set.of("platform_admin"), true); }
    private static TenantContext other(String role) { return new TenantContext("ten_cp", Set.of("*"), "u-" + role, Set.of(role), true); }
    private static TenantContext admin(String tenant) { return new TenantContext(tenant, Set.of("*"), "u-admin-" + tenant, Set.of("admin"), true); }

    private static ControlPlaneException fail(Runnable r) {
        try { r.run(); } catch (ControlPlaneException e) { return e; }
        throw new AssertionError("expected ControlPlaneException");
    }

    private static ProvisionInput in(String tenant, String plan, String status, Long fee, String cycle) {
        return new ProvisionInput(tenant, "Hospital " + tenant, true, "main", null, "District Hospital", null, "MIN-" + tenant + (seq++), "District Hospital", "Centre", "Mfoundi", "Rue 1",
                "Dr Synthetic", "director@example.invalid", "+237600000000", "admin@example.invalid", "Synthetic Admin", 40, List.of(), plan, status, fee, cycle == null ? "monthly" : cycle);
    }

    private static TenantView provision(String tenant, String plan, String status, Long fee) { return svc.provision(platform(), in(tenant, plan, status, fee, null)); }

    // ---- defaults: configured, never invented ---------------------------------------------------------------------------------
    @Test
    void shippedSettingsAreUnconfiguredAndPlansHaveNoPricesLimitsOrModules() {
        // W5 (D1075): V36600 cleared the old seeded band/trial; nothing is a default, everything reads UNCONFIGURED (null)
        for (String k : List.of("min_monthly_fee_xaf", "max_monthly_fee_xaf", "quarterly_discount_pct", "annual_discount_pct", "trial_months")) assertThat(shipped.get(k)).as(k).isNull();
        assertThat(shippedEntitlements).extracting(m -> m.get("plan_id")).containsExactlyInAnyOrder("enterprise-health-system", "regional-network-tier", "district-hospital-tier", "standard-clinic-tier", "mobile-outreach-free",
                // V60706 (feat/workspaces D7): the seven per-facility-type plans, shipped with no price, limits or modules
                "plan-hospital", "plan-health-centre", "plan-clinic", "plan-pharmacy", "plan-laboratory", "plan-imaging-centre", "plan-diagnostic-centre");
        for (var m : shippedEntitlements) {
            assertThat(m.get("max_beds")).isNull();
            assertThat(m.get("max_active_staff_users")).isNull();
            assertThat(m.get("max_facilities")).isNull();
            assertThat((java.sql.Array) m.get("api_modules")).satisfies(a -> assertThat((Object[]) a.getArray()).isEmpty());
        }
        assertThat(owner.queryForList("select 1 from platform.cp_plans where monthly_fee_xaf is not null")).isEmpty();
        assertThat(owner.queryForObject("select count(*) from platform.cp_pricing_settings", Integer.class)).isEqualTo(1);
        assertThatThrownBy(() -> owner.update("insert into platform.cp_pricing_settings (singleton) values (false)")).isInstanceOf(Exception.class);
    }

    @Test
    void unconfiguredSettingsEnforceNoBandApplyNoDiscountAndInventNoTrialEnd() {
        owner.update("update platform.cp_pricing_settings set min_monthly_fee_xaf = null, max_monthly_fee_xaf = null, quarterly_discount_pct = null, annual_discount_pct = null, trial_months = null");
        var v = svc.pricingSettings(platform());
        assertThat(v.unconfigured()).containsExactlyInAnyOrder("priceBand", "quarterlyDiscountPct", "annualDiscountPct", "trialMonths");
        provision("ten_w5a", "district-hospital-tier", "trial", 12_345L);
        assertThat(owner.queryForObject("select trial_ends_at from platform.cp_subscriptions where tenant_id = 'ten_w5a'", java.sql.Timestamp.class)).isNull();
        var prev = svc.invoicePreview(platform(), "ten_w5a", "annual");
        assertThat(prev.invoice().discountPct()).isZero();
        assertThat(prev.unconfigured()).contains("annualDiscountPct");
        assertThat(prev.note()).contains("UNCONFIGURED");
        assertThat(fail(() -> svc.provision(platform(), new ProvisionInput("ten_w5b", "H", true, "main", null, "D", null, "MIN-W5B", "D", "C", "M", "R", "Dr", "d@example.invalid", "+237600000000", "a@example.invalid", "A", 4, List.of(), "district-hospital-tier", "active", 1L, null))).kind()).isEqualTo(Kind.INVALID);   // billing cycle is a contract term, not a default
    }

    // ---- band validation -------------------------------------------------------------------------------------------------------
    @Test
    void setFeeIsRejectedOutsideTheBandAndAcceptedOnItsEdges() {
        for (long bad : new long[] {0, 4_999, 55_001, 250_000}) {
            assertThat(fail(() -> svc.setPlanFee(platform(), "standard-clinic-tier", bad)).kind()).as("fee " + bad).isEqualTo(Kind.PRICE_BAND);
        }
        assertThat(owner.queryForObject("select monthly_fee_xaf from platform.cp_plans where plan_id = 'standard-clinic-tier'", Long.class)).isNull();
        assertThat(setFee("standard-clinic-tier", 5_000L)).isEqualTo(5_000L);
        assertThat(setFee("standard-clinic-tier", 55_000L)).isEqualTo(55_000L);
        owner.update("update platform.cp_plans set monthly_fee_xaf = null");
    }

    @Test
    void provisioningAndSubscriptionChangesAreBandValidatedAndRollBack() {
        assertThat(fail(() -> provision("ten_b1", "district-hospital-tier", null, 60_000L)).kind()).isEqualTo(Kind.PRICE_BAND);
        assertThat(fail(() -> provision("ten_b1", "district-hospital-tier", null, 100L)).kind()).isEqualTo(Kind.PRICE_BAND);
        assertThat(owner.queryForObject("select count(*) from platform.tenants where tenant_id = 'ten_b1'", Integer.class)).isZero();
        provision("ten_b1", "district-hospital-tier", null, 20_000L);
        assertThat(fail(() -> svc.changeSubscription(platform(), "ten_b1", new SubscriptionChange(null, null, 55_001L, null, null))).kind()).isEqualTo(Kind.PRICE_BAND);
        assertThat(svc.changeSubscription(platform(), "ten_b1", new SubscriptionChange(null, null, 30_000L, "annual", null)).monthlyFeeXaf()).isEqualTo(30_000L);
        // a configured plan price that later falls outside a narrowed band is rejected at provisioning too (no silent use of a stale price)
        setFee("regional-network-tier", 40_000L);
        svc.setPricingSettings(platform(), new PricingInput(null, 35_000L, null, null, null));
        assertThat(fail(() -> provision("ten_b2", "regional-network-tier", null, null)).kind()).isEqualTo(Kind.PRICE_BAND);
        owner.update("update platform.cp_plans set monthly_fee_xaf = null");
    }

    @Test
    void ownersChangeTheBandAndItIsAuditedAndValidated() {
        PricingView v = svc.setPricingSettings(platform(), new PricingInput(1_000L, 200_000L, 5, 10, 2));
        assertThat(v.settings()).isEqualTo(new Pricing.Settings(1_000, 200_000, 5, 10, 2));
        assertThat(setFee("standard-clinic-tier", 150_000L)).isEqualTo(150_000L);
        assertThat(fail(() -> svc.setPricingSettings(platform(), new PricingInput(9L, 5L, null, null, null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.setPricingSettings(platform(), new PricingInput(null, null, 101, null, null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.setPricingSettings(platform(), new PricingInput(-1L, null, null, null, null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.pricingSettings(platform()).settings().maxMonthlyFeeXaf()).isEqualTo(200_000L);   // failed changes did not apply
        var entries = audit.list(other("saas_admin"), Chain.PLATFORM, "CONFIG_UPDATED", null, null, null, null, 50).items();
        assertThat(entries).anyMatch(e -> e.details().contains("Pricing settings") && e.details().contains("1000..200000") && e.actorId().equals("u-platform"));
        owner.update("update platform.cp_plans set monthly_fee_xaf = null");
    }

    // ---- entitlements ----------------------------------------------------------------------------------------------------------
    @Test
    void entitlementsAreConfigurablePerPlanValidatedAndAudited() {
        PlanDetail d = svc.setPlanEntitlements(platform(), "district-hospital-tier", new EntitlementInput(120, 30, 2, List.of("workforce", "hospital_operations", "workforce")));
        assertThat(d.maxBeds()).isEqualTo(120);
        assertThat(d.maxActiveStaffUsers()).isEqualTo(30);
        assertThat(d.maxFacilities()).isEqualTo(2);
        assertThat(d.apiModules()).containsExactly("hospital_operations", "workforce");
        assertThat(svc.planDetails(platform())).filteredOn(p -> p.planId().equals("standard-clinic-tier")).singleElement().satisfies(p -> {
            assertThat(p.maxBeds()).isNull();
            assertThat(p.apiModules()).isEmpty();
        });
        assertThat(fail(() -> svc.setPlanEntitlements(platform(), "district-hospital-tier", new EntitlementInput(-1, null, null, null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.setPlanEntitlements(platform(), "district-hospital-tier", new EntitlementInput(null, null, null, List.of("not_a_module")))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.setPlanEntitlements(platform(), "no-such-plan", new EntitlementInput(1, 1, 1, null))).kind()).isEqualTo(Kind.NOT_FOUND);
        // the database also refuses an unknown module even if Java were bypassed (same actor-bound transaction as the service)
        assertThatThrownBy(() -> tx.execute(platform(), () -> {
            app.queryForObject("select set_config('app.platform_actor', 'u-platform', true)", String.class);
            return app.queryForObject("select platform.cp_set_plan_entitlements('standard-clinic-tier', null, null, null, array['not_a_module'])", Integer.class);
        })).hasStackTraceContaining("flag module not allowed");
        // clearing: null limits, no modules
        d = svc.setPlanEntitlements(platform(), "district-hospital-tier", new EntitlementInput(null, null, null, List.of()));
        assertThat(d.maxBeds()).isNull();
        assertThat(d.apiModules()).isEmpty();
        assertThat(audit.list(other("saas_admin"), Chain.PLATFORM, "CONFIG_UPDATED", null, null, null, null, 50).items())
                .anyMatch(e -> e.details().contains("entitlements") && e.details().contains("max beds 120"));
    }

    @Test
    void provisioningAppliesThePlansFlagsAndNothingElse() {
        provision("ten_e0", "standard-clinic-tier", null, 10_000L);
        assertThat(owner.queryForObject("select count(*) from platform.tenant_feature_flags where tenant_id = 'ten_e0'", Integer.class)).as("plan without modules: all flags stay OFF").isZero();
        svc.setPlanEntitlements(platform(), "district-hospital-tier", new EntitlementInput(null, null, null, List.of("workforce", "inpatient_acute")));
        provision("ten_e1", "district-hospital-tier", null, 10_000L);
        assertThat(owner.queryForList("select flag from platform.tenant_feature_flags where tenant_id = 'ten_e1' and enabled order by flag", String.class)).containsExactly("api.inpatient_acute", "api.workforce");
        assertThat(owner.queryForObject("select count(*) from platform.tenant_feature_flags where tenant_id = 'ten_e1'", Integer.class)).isEqualTo(2);
        assertThat(audit.list(other("saas_admin"), Chain.PLATFORM, "FACILITY_PROVISIONED", null, null, null, null, 50).items())
                .anyMatch(e -> e.details().contains("ten_e1") && e.details().contains("inpatient_acute,workforce"));
        svc.setPlanEntitlements(platform(), "district-hospital-tier", new EntitlementInput(null, null, null, List.of()));
    }

    @Test
    void aPlanThatAllowsNoFacilitiesCannotProvision() {
        svc.setPlanEntitlements(platform(), "standard-clinic-tier", new EntitlementInput(null, null, 0, List.of()));
        assertThat(fail(() -> provision("ten_e2", "standard-clinic-tier", null, 10_000L)).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(owner.queryForObject("select count(*) from platform.tenants where tenant_id = 'ten_e2'", Integer.class)).isZero();
    }

    // ---- invoice preview -------------------------------------------------------------------------------------------------------
    @Test
    void invoicePreviewIsWholeXafIntegerMathWithConfigurableCycleDiscounts() {
        svc.setPricingSettings(platform(), new PricingInput(null, null, 10, 15, null));
        provision("ten_i1", "district-hospital-tier", null, 10_000L);
        var m = svc.invoicePreview(platform(), "ten_i1", null).invoice();
        assertThat(m.billingCycle()).isEqualTo("monthly");
        assertThat(m.amountDueXaf()).isEqualTo(10_000L);
        assertThat(m.discountXaf()).isZero();
        var q = svc.invoicePreview(platform(), "ten_i1", "quarterly").invoice();
        assertThat(q.grossXaf()).isEqualTo(30_000L);
        assertThat(q.discountXaf()).isEqualTo(3_000L);
        assertThat(q.amountDueXaf()).isEqualTo(27_000L);
        var a = svc.invoicePreview(platform(), "ten_i1", "annual").invoice();
        assertThat(a.grossXaf()).isEqualTo(120_000L);
        assertThat(a.discountXaf()).isEqualTo(18_000L);
        assertThat(a.amountDueXaf()).isEqualTo(102_000L);
        assertThat(a.currency()).isEqualTo("XAF");
        // the discount is floored to a whole XAF: 5001 x 3 = 15003, 10% = 1500.3 -> 1500
        assertThat(Pricing.preview(5_001L, BillingCycle.QUARTERLY, new Pricing.Settings(0, 100_000, 10, 0, 3)).discountXaf()).isEqualTo(1_500L);
        // the subscription's own cycle is used when none is asked for
        svc.changeSubscription(platform(), "ten_i1", new SubscriptionChange(null, null, null, "quarterly", null));
        assertThat(svc.invoicePreview(platform(), "ten_i1", null).invoice().amountDueXaf()).isEqualTo(27_000L);
        assertThat(fail(() -> svc.invoicePreview(platform(), "ten_i1", "weekly")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.invoicePreview(platform(), "ten_bare", null)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.invoicePreview(platform(), "ten_nope", null)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(owner.queryForObject("select count(*) from information_schema.columns where table_schema = 'platform' and table_name like 'cp\\_%' and column_name ~* 'tax|vat'", Integer.class)).isZero();
    }

    @Test
    void discountDefaultsToZeroForEveryCycle() {
        provision("ten_i2", "district-hospital-tier", null, 7_777L);
        for (String c : List.of("monthly", "quarterly", "annual")) {
            var i = svc.invoicePreview(platform(), "ten_i2", c).invoice();
            assertThat(i.discountXaf()).as(c).isZero();
            assertThat(i.amountDueXaf()).as(c).isEqualTo(7_777L * i.periodMonths());
        }
    }

    // ---- trial -----------------------------------------------------------------------------------------------------------------
    @Test
    void trialLastsTheConfiguredMonthsIsSurfacedInHealthAndNeverAutoSuspends() {
        provision("ten_t1", "district-hospital-tier", "trial", 10_000L);
        assertThat(owner.queryForObject("select trial_ends_at from platform.cp_subscriptions where tenant_id = 'ten_t1'", java.sql.Timestamp.class).toInstant()).isEqualTo(Instant.parse("2030-09-01T08:00:00Z"));
        var h = svc.health(platform(), "ten_t1");
        assertThat(h.status()).isEqualTo("trial");
        assertThat(h.trial().state()).isEqualTo(Pricing.TrialState.ACTIVE);
        assertThat(h.trial().daysRemaining()).isEqualTo(92L);
        assertThat(svc.invoicePreview(platform(), "ten_t1", null).note()).contains("trial");
        // past the end date: EXPIRED is reported, the status is NOT changed (owner decision, docs/LAUNCH_BLOCKERS.md)
        NOW.set(Instant.parse("2030-09-04T09:00:00Z"));
        h = svc.health(platform(), "ten_t1");
        assertThat(h.trial().state()).isEqualTo(Pricing.TrialState.EXPIRED);
        assertThat(h.trial().daysOverdue()).isEqualTo(3L);
        assertThat(h.status()).isEqualTo("trial");
        assertThat(owner.queryForObject("select status from platform.cp_subscriptions where tenant_id = 'ten_t1'", String.class)).isEqualTo("trial");
        // converting ends the trial state; the dates are kept and never reset
        svc.changeSubscription(platform(), "ten_t1", new SubscriptionChange(null, "active", null, null, null));
        assertThat(svc.health(platform(), "ten_t1").trial().state()).isEqualTo(Pricing.TrialState.CONVERTED);
        svc.changeSubscription(platform(), "ten_t1", new SubscriptionChange(null, "trial", null, null, null));
        assertThat(owner.queryForObject("select trial_ends_at from platform.cp_subscriptions where tenant_id = 'ten_t1'", java.sql.Timestamp.class).toInstant()).isEqualTo(Instant.parse("2030-09-01T08:00:00Z"));
        // no trial at all
        provision("ten_t2", "district-hospital-tier", null, 10_000L);
        assertThat(svc.health(platform(), "ten_t2").trial().state()).isEqualTo(Pricing.TrialState.NONE);
        // trial length is a setting
        NOW.set(Instant.parse("2030-06-01T08:00:00Z"));
        svc.setPricingSettings(platform(), new PricingInput(null, null, null, null, 1));
        provision("ten_t3", "district-hospital-tier", "trial", 10_000L);
        assertThat(owner.queryForObject("select trial_ends_at from platform.cp_subscriptions where tenant_id = 'ten_t3'", java.sql.Timestamp.class).toInstant()).isEqualTo(Instant.parse("2030-07-01T08:00:00Z"));
        // a plain status change to trial for a tenant that never had one starts the configured trial
        svc.changeSubscription(platform(), "ten_t2", new SubscriptionChange(null, "trial", null, null, null));
        assertThat(svc.health(platform(), "ten_t2").trial().state()).isEqualTo(Pricing.TrialState.ACTIVE);
    }

    @Test
    void pureTrialRules() {
        Instant s = Instant.parse("2030-01-31T00:00:00Z");
        assertThat(Pricing.trialEnd(s, 3)).isEqualTo(Instant.parse("2030-04-30T00:00:00Z"));
        Instant e = Pricing.trialEnd(s, 3);
        assertThat(Pricing.trialHealth("trial", s, e, e.minusSeconds(1)).state()).isEqualTo(Pricing.TrialState.ACTIVE);
        assertThat(Pricing.trialHealth("trial", s, e, e).state()).as("the end instant itself is expired").isEqualTo(Pricing.TrialState.EXPIRED);
        assertThat(Pricing.trialHealth("active", s, e, e.minus(Duration.ofDays(1))).state()).isEqualTo(Pricing.TrialState.CONVERTED);
        assertThat(Pricing.trialHealth("trial", null, null, e).state()).isEqualTo(Pricing.TrialState.NONE);
    }

    @Test
    void bandBoundariesArePure() {
        var set = new Pricing.Settings(5_000, 55_000, 0, 0, 3);
        assertThat(Pricing.inBand(5_000, set)).isEqualTo(5_000L);
        assertThat(Pricing.inBand(55_000, set)).isEqualTo(55_000L);
        assertThatThrownBy(() -> Pricing.inBand(4_999, set)).isInstanceOf(Pricing.PriceBandException.class);
        assertThatThrownBy(() -> Pricing.inBand(55_001, set)).isInstanceOf(Pricing.PriceBandException.class);
        assertThatThrownBy(() -> Pricing.inBand(Long.MIN_VALUE, set)).isInstanceOf(Pricing.PriceBandException.class);
    }

    // ---- enforcement of plan limits --------------------------------------------------------------------------------------------
    private static void setLimits(String plan, Integer beds, Integer staff) {
        svc.setPlanEntitlements(platform(), plan, new EntitlementInput(beds, staff, null, List.of()));
    }

    @Test
    void bedsAreRejectedBeyondTheLimitOnlyWhenOneIsSetAndCountPerTenant() {
        provision("ten_g1", "district-hospital-tier", null, 10_000L);
        provision("ten_g2", "standard-clinic-tier", null, 10_000L);
        InpatientService inpatient = new InpatientService(tx, new JdbcInpatientRepository(app), null, null, null, CLOCK).withEntitlements(new JdbcEntitlementLimits(app));
        String w1 = inpatient.createWard(admin("ten_g1"), "main", "Ward A", WardCategory.GENERAL, 50).id();
        String w2 = inpatient.createWard(admin("ten_g2"), "main", "Ward A", WardCategory.GENERAL, 50).id();
        for (int i = 0; i < 4; i++) inpatient.addBed(admin("ten_g1"), w1, "B" + i);   // no limit configured: unlimited
        setLimits("district-hospital-tier", 5, null);
        inpatient.addBed(admin("ten_g1"), w1, "B4");   // the 5th is allowed
        assertThatThrownBy(() -> inpatient.addBed(admin("ten_g1"), w1, "B5")).isInstanceOf(EntitlementExceededException.class)
                .satisfies(e -> {
                    var x = (EntitlementExceededException) e;
                    assertThat(x.resource()).isEqualTo("beds");
                    assertThat(x.limit()).isEqualTo(5L);
                    assertThat(x.current()).isEqualTo(5L);
                });
        assertThat(owner.queryForObject("select count(*) from inpatient_acute.bed where tenant_id = 'ten_g1'", Integer.class)).isEqualTo(5);   // nothing was written
        // another tenant on a plan WITHOUT a limit is unaffected, and its beds are not counted against ten_g1
        for (int i = 0; i < 7; i++) inpatient.addBed(admin("ten_g2"), w2, "B" + i);
        // raising or clearing the limit takes effect at once
        setLimits("district-hospital-tier", 6, null);
        inpatient.addBed(admin("ten_g1"), w1, "B5");
        setLimits("district-hospital-tier", null, null);
        inpatient.addBed(admin("ten_g1"), w1, "B6");
        assertThat(owner.queryForObject("select count(*) from inpatient_acute.bed where tenant_id = 'ten_g1'", Integer.class)).isEqualTo(7);
    }

    @Test
    void activeStaffUsersAreRejectedBeyondTheLimitOnlyWhenOneIsSet() {
        provision("ten_u1", "district-hospital-tier", null, 10_000L);
        provision("ten_w5b", "standard-clinic-tier", null, 10_000L);
        var members = new UserMembershipService(tx, new JdbcUserMembershipRepository(app), new JdbcRoleRepository(app), new LoggingClaimsPublisher(), CLOCK).withEntitlements(new JdbcEntitlementLimits(app));
        members.create(admin("ten_u1"), "uid-u1-a", "A", List.of("main"), null);
        members.create(admin("ten_u1"), "uid-u1-b", "B", List.of("main"), null);
        members.create(admin("ten_u1"), "uid-u1-c", "C", List.of("main"), null);   // no limit: unlimited
        setLimits("district-hospital-tier", null, 3);
        assertThatThrownBy(() -> members.create(admin("ten_u1"), "uid-u1-d", "D", List.of("main"), null)).isInstanceOf(EntitlementExceededException.class)
                .satisfies(e -> assertThat(((EntitlementExceededException) e).resource()).isEqualTo("active staff users"));
        assertThat(owner.queryForObject("select count(*) from platform.user_memberships where tenant_id = 'ten_u1'", Integer.class)).isEqualTo(3);
        // suspended users do not count; reactivating one beyond the limit is refused
        var b = members.get(admin("ten_u1"), "uid-u1-b");
        members.suspend(admin("ten_u1"), "uid-u1-b", b.version(), "left");
        members.create(admin("ten_u1"), "uid-u1-d", "D", List.of("main"), null);
        var b2 = members.get(admin("ten_u1"), "uid-u1-b");
        assertThatThrownBy(() -> members.reactivate(admin("ten_u1"), "uid-u1-b", b2.version(), "back")).isInstanceOf(EntitlementExceededException.class);
        // the other tenant (plan without a limit) is not affected by ten_u1's count
        for (int i = 0; i < 5; i++) members.create(admin("ten_w5b"), "uid-u2-" + i, "U" + i, List.of("main"), null);
        setLimits("district-hospital-tier", null, null);
    }

    @Test
    void limitsAreVisibleOnlyToTheCallingTenantAndAUnsubscribedTenantIsUnlimited() {
        provision("ten_v1", "district-hospital-tier", null, 10_000L);
        provision("ten_v2", "standard-clinic-tier", null, 10_000L);
        setLimits("district-hospital-tier", 11, 22);
        setLimits("standard-clinic-tier", 33, 44);
        var lim = new JdbcEntitlementLimits(app);
        var l1 = tx.execute(admin("ten_v1"), lim::current);
        var l2 = tx.execute(admin("ten_v2"), lim::current);
        assertThat(l1.maxBeds()).isEqualTo(11L);
        assertThat(l1.maxActiveStaffUsers()).isEqualTo(22L);
        assertThat(l2.maxBeds()).isEqualTo(33L);
        assertThat(tx.execute(admin("ten_bare"), lim::current)).isEqualTo(com.opeshealth.platform.application.EntitlementLimits.Limits.UNLIMITED);
        assertThat(tx.execute(admin("ten_v1"), () -> app.queryForList("select * from platform.tenant_entitlements()")).size()).as("one row: only the caller's own plan").isEqualTo(1);
        setLimits("district-hospital-tier", null, null);
        setLimits("standard-clinic-tier", null, null);
    }

    @Test
    void entitlementProblemIsRfc9457Conflict() throws Exception {
        @org.springframework.web.bind.annotation.RestController
        class Thrower {
            @org.springframework.web.bind.annotation.GetMapping("/x")
            String x() { throw new EntitlementExceededException("beds", 5, 5); }
        }
        MockMvc m = MockMvcBuilders.standaloneSetup(new Thrower()).setControllerAdvice(new ProblemAdvice()).build();
        m.perform(get("/x")).andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("ENTITLEMENT_LIMIT_EXCEEDED")).andExpect(jsonPath("$.resource").value("beds"))
                .andExpect(jsonPath("$.limit").value(5)).andExpect(jsonPath("$.type").value("https://opeshealth.example/problems/entitlement-limit-exceeded"));
    }

    // ---- isolation of the control plane ----------------------------------------------------------------------------------------
    @Test
    void theAppRoleCannotReachThePricingTablesAndTheFunctionsNeedAVerifiedActor() {
        for (String t : List.of("cp_pricing_settings", "cp_plan_entitlements"))
            assertThatThrownBy(() -> tx.execute(platform(), () -> app.queryForList("select * from platform." + t))).as(t).hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> tx.execute(platform(), () -> app.update("update platform.cp_pricing_settings set max_monthly_fee_xaf = 1"))).hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> tx.execute(platform(), () -> app.queryForList("select * from platform.cp_get_pricing()"))).hasStackTraceContaining("without a verified platform actor");
        assertThatThrownBy(() -> tx.execute(platform(), () -> app.queryForObject("select platform.cp_set_pricing(0, 1, 0, 0, 0)", Integer.class))).hasStackTraceContaining("without a verified platform actor");
        assertThatThrownBy(() -> tx.execute(platform(), () -> app.queryForObject("select platform.cp_set_plan_entitlements('standard-clinic-tier', 1, 1, 1, '{}')", Integer.class))).hasStackTraceContaining("without a verified platform actor");
        assertThatThrownBy(() -> tx.execute(platform(), () -> app.queryForObject("select platform.cp_set_trial('ten_cp', now(), now() + interval '1 day')", Integer.class))).hasStackTraceContaining("without a verified platform actor");
        assertThat(owner.queryForObject("select max_monthly_fee_xaf from platform.cp_pricing_settings", Long.class)).isEqualTo(55_000L);
    }

    @Test
    void everyNewServiceMethodNeedsPlatformAdmin() {
        provision("ten_r1", "district-hospital-tier", null, 10_000L);
        for (TenantContext c : List.of(other("admin"), other("saas_admin"), other("clinician"), admin("ten_r1"))) {
            assertThat(fail(() -> svc.pricingSettings(c)).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.setPricingSettings(c, new PricingInput(1L, 2L, null, null, null))).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.planDetails(c)).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.setPlanEntitlements(c, "standard-clinic-tier", new EntitlementInput(1, 1, 1, List.of()))).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.invoicePreview(c, "ten_r1", null)).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.health(c, "ten_r1")).kind()).isEqualTo(Kind.FORBIDDEN);
        }
        assertThat(owner.queryForObject("select max_monthly_fee_xaf from platform.cp_pricing_settings", Long.class)).isEqualTo(55_000L);
    }

    // ---- HTTP ------------------------------------------------------------------------------------------------------------------
    @Test
    void httpEndpointsFlagOff404Role403BandProblem422AndHappyPath() throws Exception {
        String base = "/api/v1/platform/control-plane";
        TenantContextHolder.set(new TenantContext("ten_bare", Set.of("*"), "u-platform", Set.of("platform_admin"), true));   // flag off
        for (String p : List.of("/plans", "/pricing-settings", "/tenants/x/health", "/tenants/x/invoice-preview")) mvc.perform(get(base + p)).andExpect(status().isNotFound());
        mvc.perform(put(base + "/pricing-settings").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNotFound());
        TenantContextHolder.set(other("admin"));
        mvc.perform(get(base + "/pricing-settings")).andExpect(status().isForbidden());
        mvc.perform(put(base + "/plans/standard-clinic-tier/entitlements").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        TenantContextHolder.set(platform());
        mvc.perform(get(base + "/pricing-settings")).andExpect(status().isOk()).andExpect(jsonPath("$.settings.minMonthlyFeeXaf").value(5000)).andExpect(jsonPath("$.settings.maxMonthlyFeeXaf").value(55000));
        var res = mvc.perform(put(base + "/plans/standard-clinic-tier/price").contentType(MediaType.APPLICATION_JSON).content("{\"monthlyFeeXaf\":56000}"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.title").value("PRICE_BAND")).andExpect(content().string(org.hamcrest.Matchers.containsString("55000"))).andReturn().getResponse().getContentAsString();
        assertThat(res).doesNotContain("SQL").doesNotContain("Exception");
        mvc.perform(put(base + "/plans/standard-clinic-tier/price").contentType(MediaType.APPLICATION_JSON).content("{\"monthlyFeeXaf\":25000}")).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("draft"));   // D1100: a proposal
        assertThat(owner.queryForObject("select monthly_fee_xaf from platform.cp_plans where plan_id = 'standard-clinic-tier'", Long.class)).isNull();   // nothing applied yet
        approvals.approve(checker(), owner.queryForObject("select max(id) from platform.cp_change", Long.class), null);
        mvc.perform(put(base + "/plans/standard-clinic-tier/entitlements").contentType(MediaType.APPLICATION_JSON).content("{\"maxBeds\":10,\"maxActiveStaffUsers\":5,\"apiModules\":[\"workforce\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.maxBeds").value(10)).andExpect(jsonPath("$.maxFacilities").doesNotExist()).andExpect(jsonPath("$.apiModules[0]").value("workforce"));
        mvc.perform(put(base + "/plans/standard-clinic-tier/entitlements").contentType(MediaType.APPLICATION_JSON).content("{\"apiModules\":[\"nope\"]}")).andExpect(status().isBadRequest());
        mvc.perform(get(base + "/plans")).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id=='standard-clinic-tier')].maxBeds").value(10)).andExpect(jsonPath("$[?(@.id=='standard-clinic-tier')].monthlyFeeXaf").value(25000));
        mvc.perform(put(base + "/pricing-settings").contentType(MediaType.APPLICATION_JSON).content("{\"minMonthlyFeeXaf\":9,\"maxMonthlyFeeXaf\":5}")).andExpect(status().isBadRequest());
        provision("ten_h1", "district-hospital-tier", "trial", 10_000L);
        mvc.perform(get(base + "/tenants/ten_h1/health")).andExpect(status().isOk()).andExpect(jsonPath("$.trial.state").value("ACTIVE"));
        mvc.perform(get(base + "/tenants/ten_h1/invoice-preview?cycle=annual")).andExpect(status().isOk()).andExpect(jsonPath("$.invoice.amountDueXaf").value(120000));
        mvc.perform(get(base + "/tenants/ten_h1/invoice-preview?cycle=bogus")).andExpect(status().isBadRequest());
        mvc.perform(get(base + "/tenants/ten_nope1/health")).andExpect(status().isNotFound());
        svc.setPlanEntitlements(platform(), "standard-clinic-tier", new EntitlementInput(null, null, null, List.of()));
        owner.update("update platform.cp_plans set monthly_fee_xaf = null");
    }
}
