package com.opeshealth.control_plane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.control_plane.api.ControlPlaneController;
import com.opeshealth.control_plane.api.ControlPlaneProblemAdvice;
import com.opeshealth.control_plane.application.ControlPlaneException;
import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.ControlPlaneService;
import com.opeshealth.control_plane.application.ControlPlaneService.*;
import com.opeshealth.control_plane.domain.ControlPlane.ImpersonationPolicy;
import com.opeshealth.control_plane.infrastructure.JdbcControlPlaneRepository;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.infrastructure.JdbcAuditRepository;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.ApiProducts;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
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
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Control plane on real PostgreSQL as the NOBYPASSRLS app role: platform-role gating, no direct table access, tenant isolation unchanged, audit, impersonation. */
class ControlPlaneServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RlsTenantScopedTransactions tx;
    private static ControlPlaneService svc;
    private static AuditService audit;
    private static JdbcControlPlaneRepository repo;
    private static MockMvc mvc;
    private static final AtomicReference<Instant> NOW = new AtomicReference<>(Instant.parse("2030-06-01T08:00:00Z"));
    private static final Clock CLOCK = new Clock() {
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId z) { return this; }
        @Override public Instant instant() { return NOW.get(); }
    };
    private static JdbcTenantFeatureFlags flags;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ControlPlaneServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cp_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_cp', 'Control plane home'), ('ten_x', 'Existing X'), ('ten_y', 'Existing Y')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_cp', 'api.platform_admin', true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        // D360: the shipped default price band (5000..55000) is validated by PricingConfigTest; these pre-existing tests use arbitrary synthetic fees, so the band is opened wide here
        owner.update("update platform.cp_pricing_settings set min_monthly_fee_xaf = 0, max_monthly_fee_xaf = 1000000000");
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cp_login", "postgres"), "cp_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        flags = new JdbcTenantFeatureFlags(tx, app);
        audit = new AuditService(tx, new JdbcAuditRepository(app), CLOCK);
        repo = new JdbcControlPlaneRepository(app);
        svc = new ControlPlaneService(tx, repo, audit, CLOCK, ImpersonationPolicy.PLACEHOLDER);
        approvals = new com.opeshealth.control_plane.application.PlatformApprovalService(tx, repo, new com.opeshealth.control_plane.infrastructure.JdbcPlatformPricingRepository(app), audit);
        mvc = MockMvcBuilders.standaloneSetup(new ControlPlaneController(svc, flags)).setControllerAdvice(new ControlPlaneProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); NOW.set(Instant.parse("2030-06-01T08:00:00Z")); }

    private static com.opeshealth.control_plane.application.PlatformApprovalService approvals;
    private static TenantContext checker() { return new TenantContext("ten_cp", Set.of("*"), "u-checker", Set.of("platform_admin"), true); }

    /** D1100: a plan fee is PROPOSED, then approved by a DIFFERENT platform admin; returns the fee now stored. */
    private static Long setFee(String plan, long fee) {
        var c = svc.setPlanFee(platform(), plan, fee);
        approvals.approve(checker(), c.id(), null);
        return owner.queryForObject("select monthly_fee_xaf from platform.cp_plans where plan_id = ?", Long.class, plan);
    }

    private static TenantContext platform() { return new TenantContext("ten_cp", Set.of("*"), "u-platform", Set.of("platform_admin"), true); }
    private static TenantContext platformNoMfa() { return new TenantContext("ten_cp", Set.of("*"), "u-platform", Set.of("platform_admin"), false); }
    private static TenantContext other(String role) { return new TenantContext("ten_cp", Set.of("*"), "u-" + role, Set.of(role), true); }
    private static TenantContext tenantAdmin(String tenant) { return new TenantContext(tenant, Set.of("*"), "u-admin", Set.of("admin"), true); }

    private static ControlPlaneException fail(Runnable r) {
        try { r.run(); } catch (ControlPlaneException e) { return e; }
        throw new AssertionError("expected ControlPlaneException");
    }

    private static ProvisionInput in(String tenant, String code, Long fee) {
        return new ProvisionInput(tenant, "Hospital " + tenant, true, "main", null, "District Hospital", null, code, "District Hospital", "Centre", "Mfoundi", "Rue 1, Yaounde",
                "Dr Synthetic", "director@example.invalid", "+237600000000", "admin@example.invalid", "Synthetic Admin", 40, List.of("Pharmacy Store"), "district-hospital-tier", null, fee, "monthly");
    }

    private static TenantView provision(String tenant, String code, long fee) { return svc.provision(platform(), in(tenant, code, fee)); }

    private static int count(TenantContext c, String sql) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class)); }

    // ---- isolation -----------------------------------------------------------------------------------------------------------
    @Test
    void theAppRoleCannotTouchTheControlPlaneTablesOrCallTheFunctionsWithoutAnActor() {
        for (String t : List.of("cp_plans", "cp_subscriptions", "cp_tenant_profiles", "cp_impersonation_sessions"))
            assertThatThrownBy(() -> tx.execute(platform(), () -> app.queryForList("select * from platform." + t))).as(t).hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> tx.execute(platform(), () -> app.update("update platform.cp_plans set monthly_fee_xaf = 1"))).hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> tx.execute(platform(), () -> app.update("insert into platform.tenants (tenant_id, display_name) values ('ten_evil', 'x')"))).hasStackTraceContaining("permission denied");
        // the definer functions refuse to run without the verified platform actor
        assertThatThrownBy(() -> tx.execute(platform(), () -> app.queryForList("select * from platform.cp_tenant_rows(null, null, 10)"))).hasStackTraceContaining("without a verified platform actor");
        assertThatThrownBy(() -> tx.execute(platform(), () -> app.queryForObject("select platform.cp_end_impersonation(gen_random_uuid(), now())", Integer.class))).hasStackTraceContaining("without a verified platform actor");
    }

    @Test
    void tenantRlsIsUnchangedARegularTenantStillSeesOnlyItself() {
        provision("ten_iso1", "MIN-ISO-1", 100);
        provision("ten_iso2", "MIN-ISO-2", 100);
        assertThat(count(tenantAdmin("ten_iso1"), "select count(*) from platform.tenants")).isEqualTo(1);
        assertThat(count(tenantAdmin("ten_iso1"), "select count(*) from platform.facilities")).isEqualTo(1);
        assertThat(count(tenantAdmin("ten_iso2"), "select count(*) from platform.tenants where tenant_id = 'ten_iso1'")).isZero();
        // the platform role cannot be assumed by SQL from the app connection
        assertThatThrownBy(() -> tx.execute(tenantAdmin("ten_iso1"), () -> { app.execute("set local role opes_platform_admin"); return 1; })).isInstanceOf(Exception.class);
        assertThat(owner.queryForObject("select rolbypassrls or rolsuper or rolcanlogin from pg_roles where rolname = 'opes_platform_admin'", Boolean.class)).isFalse();
    }

    // ---- role gating ---------------------------------------------------------------------------------------------------------
    @Test
    void everyOperationNeedsThePlatformAdminRole() {
        for (String role : List.of("admin", "saas_admin", "clinician", "patient")) {
            var c = other(role);
            assertThat(fail(() -> svc.listTenants(c, null, 10)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.getTenant(c, "ten_x")).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.provision(c, in("ten_nope", "MIN-NOPE", 1L))).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.changeSubscription(c, "ten_x", new SubscriptionChange(null, "suspended", null, null, null))).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.metrics(c)).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.plans(c)).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.setPlanFee(c, "standard-clinic-tier", 1L)).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.startImpersonation(c, "ten_x", "investigating a ticket", 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        }
        assertThat(owner.queryForObject("select count(*) from platform.tenants where tenant_id = 'ten_nope'", Integer.class)).isZero();
    }

    // ---- provisioning and subscriptions --------------------------------------------------------------------------------------
    @Test
    void provisioningCreatesTenantFacilitySubscriptionAndAuditsItWithFlagsOffAndNoSecret() {
        TenantView v = provision("ten_p1", "MIN-P-1", 450_000);
        assertThat(v.status()).isEqualTo("active");
        assertThat(v.facilityIds()).containsExactly("main");
        assertThat(v.monthlyFeeXaf()).isEqualTo(450_000L);
        assertThat(v.billingCycle()).isEqualTo("monthly");
        assertThat(owner.queryForObject("select ai_enabled from platform.tenants where tenant_id = 'ten_p1'", Boolean.class)).isFalse();
        assertThat(owner.queryForObject("select count(*) from platform.tenant_feature_flags where tenant_id = 'ten_p1'", Integer.class)).isZero();
        // platform audit chain of the control-plane tenant: FACILITY_PROVISIONED, actor = caller, no admin e-mail in the details
        var page = audit.list(other("saas_admin"), Chain.PLATFORM, "FACILITY_PROVISIONED", null, null, null, null, 50);
        var e = page.items().stream().filter(x -> x.details().contains("ten_p1")).findFirst().orElseThrow();
        assertThat(e.actorId()).isEqualTo("u-platform");
        assertThat(e.details()).doesNotContain("admin@example.invalid").doesNotContain("@");
        assertThat(audit.verify(other("saas_admin"), Chain.PLATFORM).intact()).isTrue();
        // no secret column anywhere in the control-plane tables
        assertThat(owner.queryForList("select column_name from information_schema.columns where table_schema = 'platform' and table_name like 'cp\\_%' and column_name ~* '(password|secret|token|key_hash|credential)'", String.class)).isEmpty();
        // duplicates
        assertThat(fail(() -> provision("ten_p1", "MIN-P-OTHER", 1)).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> provision("ten_p9", "min-p-1", 1)).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(owner.queryForObject("select count(*) from platform.tenants where tenant_id = 'ten_p9'", Integer.class)).isZero();   // rolled back as a whole
    }

    @Test
    void provisioningWelcomesTheFirstAdministratorAfterTheCommitAndAMailFailureNeverBreaksIt() {
        List<com.opeshealth.platform.application.mail.WelcomeMailer.Welcome> sent = new java.util.concurrent.CopyOnWriteArrayList<>();
        ControlPlaneService welcoming = new ControlPlaneService(tx, repo, audit, CLOCK, ImpersonationPolicy.PLACEHOLDER).withWelcomeMailer(sent::add);
        TenantView v = welcoming.provision(platform(), in("ten_w1", "MIN-W-1", 450_000L));
        assertThat(sent).hasSize(1);
        var w = sent.get(0);
        assertThat(w.kind()).isEqualTo("welcome_tenant_admin");
        assertThat(w.email()).isEqualTo("admin@example.invalid");
        assertThat(w.fullName()).isEqualTo("Synthetic Admin");
        assertThat(w.facilityName()).isEqualTo("Hospital ten_w1");
        assertThat(w.role()).isEqualTo("admin");
        assertThat(w.relatedRef()).isEqualTo(v.tenantId());
        // a refused provisioning sends nothing
        assertThat(fail(() -> welcoming.provision(platform(), in("ten_w1", "MIN-W-OTHER", 1L))).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(sent).hasSize(1);
        // a mailer that throws can never fail (or roll back) the provisioning
        ControlPlaneService broken = new ControlPlaneService(tx, repo, audit, CLOCK, ImpersonationPolicy.PLACEHOLDER)
                .withWelcomeMailer(x -> { throw new IllegalStateException("smtp down"); });
        assertThat(broken.provision(platform(), in("ten_w2", "MIN-W-2", 450_000L)).tenantId()).isEqualTo("ten_w2");
        assertThat(owner.queryForObject("select count(*) from platform.tenants where tenant_id = 'ten_w2'", Integer.class)).isEqualTo(1);
    }

    @Test
    void feesAreWholeXafAndNeverInvented() {
        assertThat(fail(() -> svc.provision(platform(), in("ten_f1", "MIN-F-1", null))).kind()).isEqualTo(Kind.INVALID);   // plan has no configured price: no silent fallback
        assertThat(fail(() -> svc.provision(platform(), in("ten_f2", "MIN-F-2", -5L))).kind()).isEqualTo(Kind.INVALID);
        assertThat(owner.queryForList("select plan_id from platform.cp_plans where monthly_fee_xaf is not null")).as("no price is shipped").isEmpty();
        assertThat(setFee("standard-clinic-tier", 12_345L)).isEqualTo(12_345L);
        var p = new ProvisionInput("ten_f3", "Clinic F3", false, "main", null, null, null, "MIN-F-3", "Integrated Health Centre (CSI)", "Littoral", "Douala", "Akwa", null, null, null,
                "a@example.invalid", "A", 5, null, "standard-clinic-tier", "trial", null, "annual");
        TenantView v = svc.provision(platform(), p);
        assertThat(v.monthlyFeeXaf()).isEqualTo(12_345L);
        assertThat(v.status()).isEqualTo("trial");
        assertThat(v.billingCycle()).isEqualTo("annual");
        assertThat(fail(() -> svc.setPlanFee(platform(), "standard-clinic-tier", -1L)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.setPlanFee(platform(), "no-such-plan", 1L)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(owner.queryForObject("select data_type from information_schema.columns where table_name = 'cp_subscriptions' and column_name = 'monthly_fee_xaf'", String.class)).isEqualTo("bigint");
        owner.update("update platform.cp_plans set monthly_fee_xaf = null where plan_id = 'standard-clinic-tier'");
    }

    // ---- workspaces (feat/workspaces): pharmacy provisioning, facility type and services ---------------------------------------------
    @Test
    void provisioningAPharmacyWorksAndSetsTypeAndDefaultServices() {
        var ph = new ProvisionInput("ten_ph1", "Pharmacie Synthetique", false, "main", null, null, null, "MIN-PH-1", "Pharmacy", "Centre", "Mfoundi", "Rue 2",
                null, null, null, "owner@example.invalid", "Synthetic Owner", 0, null, "plan-pharmacy", "trial", 7_500L, "monthly");
        TenantView v = svc.provision(platform(), ph);
        assertThat(v.category()).isEqualTo("Pharmacy");
        assertThat(owner.queryForObject("select facility_type from platform.facilities where tenant_id = 'ten_ph1' and facility_id = 'main'", String.class)).isEqualTo("pharmacy");
        assertThat(owner.queryForObject("select array_to_string(services, ',') from platform.facilities where tenant_id = 'ten_ph1'", String.class)).isEqualTo("pharmacy_dispensing");
        // explicit type + services win; common services are dropped (always on); unknown services / types are refused
        var lab = new ProvisionInput("ten_dx1", "Diagnostic Synthetique", false, "main", null, null, null, "MIN-DX-1", "Diagnostic Centre", "Centre", "Mfoundi", "Rue 3",
                null, null, null, "owner@example.invalid", "Synthetic Owner", 0, null, "plan-diagnostic-centre", "trial", 10_000L, "monthly", "diagnostic_centre",
                List.of("laboratory", "imaging", "billing", "telehealth"));
        svc.provision(platform(), lab);
        assertThat(owner.queryForObject("select array_to_string(services, ',') from platform.facilities where tenant_id = 'ten_dx1'", String.class)).isEqualTo("laboratory,imaging,telehealth");
        for (String c : List.of("Clinic", "Laboratory", "Imaging Centre")) {
            String id = "ten_c" + Math.abs(c.hashCode() % 1000);
            svc.provision(platform(), new ProvisionInput(id, "Synthetic " + c, false, "main", null, null, null, "MIN-" + id, c, "Centre", "Mfoundi", "Rue 4",
                    null, null, null, "owner@example.invalid", "Synthetic Owner", 0, null, "plan-clinic", "trial", 5_000L, "monthly"));
        }
        assertThat(fail(() -> svc.provision(platform(), new ProvisionInput("ten_bad1", "Bad", false, "main", null, null, null, "MIN-BAD-1", "Clinic", "C", "M", "R",
                null, null, null, "o@example.invalid", "O", 0, null, "plan-clinic", "trial", 5_000L, "monthly", "spaceport", null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.provision(platform(), new ProvisionInput("ten_bad2", "Bad", false, "main", null, null, null, "MIN-BAD-2", "Clinic", "C", "M", "R",
                null, null, null, "o@example.invalid", "O", 0, null, "plan-clinic", "trial", 5_000L, "monthly", "clinic", List.of("wards")))).kind()).isEqualTo(Kind.INVALID);
        assertThat(owner.queryForList("select plan_id from platform.cp_plans where facility_type is not null and monthly_fee_xaf is not null")).as("no per-type price is shipped").isEmpty();
    }

    @Test
    void statusAndPlanChangesAreAuditedDeprovisioningIsSoftAndFinalAndOwnTenantIsProtected() {
        provision("ten_s1", "MIN-S-1", 1000);
        TenantView v = svc.changeSubscription(platform(), "ten_s1", new SubscriptionChange(null, "suspended", null, null, "unpaid invoice"));
        assertThat(v.status()).isEqualTo("suspended");
        v = svc.changeSubscription(platform(), "ten_s1", new SubscriptionChange("regional-network-tier", null, 2000L, "annual", null));
        assertThat(v.planId()).isEqualTo("regional-network-tier");
        assertThat(v.monthlyFeeXaf()).isEqualTo(2000L);
        var actions = audit.list(other("saas_admin"), Chain.PLATFORM, null, null, null, null, null, 200).items().stream().filter(x -> x.details().contains("ten_s1")).map(x -> x.action()).toList();
        assertThat(actions).contains("STATUS_TOGGLED", "SUBSCRIPTION_CHANGE", "FACILITY_PROVISIONED");
        assertThat(audit.list(other("saas_admin"), Chain.PLATFORM, "STATUS_TOGGLED", null, null, null, null, 50).items().get(0).details()).contains("from \"active\" to \"suspended\"");
        assertThat(fail(() -> svc.changeSubscription(platform(), "ten_s1", new SubscriptionChange(null, "bogus", null, null, null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.changeSubscription(platform(), "ten_s1", new SubscriptionChange("no-such-plan", null, null, null, null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.changeSubscription(platform(), "ten_s1", new SubscriptionChange(null, null, -1L, null, null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.changeSubscription(platform(), "ten_s1", new SubscriptionChange(null, null, null, null, null))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.changeSubscription(platform(), "ten_missing", new SubscriptionChange(null, "active", null, null, null))).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.changeSubscription(platform(), "ten_s1", new SubscriptionChange(null, "deprovisioned", null, null, null))).kind()).isEqualTo(Kind.INVALID);   // reason required
        v = svc.changeSubscription(platform(), "ten_s1", new SubscriptionChange(null, "deprovisioned", null, null, "contract ended"));
        assertThat(v.status()).isEqualTo("deprovisioned");
        assertThat(owner.queryForObject("select count(*) from platform.tenants where tenant_id = 'ten_s1'", Integer.class)).isEqualTo(1);   // soft: never a hard delete
        assertThat(fail(() -> svc.changeSubscription(platform(), "ten_s1", new SubscriptionChange(null, "active", null, null, null))).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.startImpersonation(platform(), "ten_s1", "support for a deprovisioned tenant", 5)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.changeSubscription(platform(), "ten_cp", new SubscriptionChange(null, "suspended", null, null, null))).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(audit.verify(other("saas_admin"), Chain.PLATFORM).intact()).isTrue();
    }

    @Test
    void metricsCountByStatusAndExcludeDeprovisioned() {
        provision("ten_m1", "MIN-M-1", 300);
        provision("ten_m2", "MIN-M-2", 700);
        svc.changeSubscription(platform(), "ten_m2", new SubscriptionChange(null, "past_due", null, null, null));
        var before = svc.metrics(platform());
        provision("ten_m3", "MIN-M-3", 50);
        svc.changeSubscription(platform(), "ten_m3", new SubscriptionChange(null, "deprovisioned", null, null, "test removal"));
        assertThat(svc.metrics(platform())).isEqualTo(before);
        assertThat(before.pastDueHospitals()).isGreaterThanOrEqualTo(1);
        assertThat(before.totalBeds()).isGreaterThanOrEqualTo(80);
    }

    @Test
    void listingIsPagedAndReadable() {
        provision("ten_l1", "MIN-L-1", 1);
        provision("ten_l2", "MIN-L-2", 1);
        var page = svc.listTenants(platform(), null, 2);
        assertThat(page.items()).hasSize(2);
        assertThat(page.nextCursor()).isNotNull();
        var next = svc.listTenants(platform(), page.nextCursor(), 200);
        assertThat(next.items()).isNotEmpty();
        assertThat(next.items().get(0).tenantId()).isGreaterThan(page.nextCursor());
        assertThat(svc.getTenant(platform(), "ten_l1").minsanteCode()).isEqualTo("MIN-L-1");
        assertThat(fail(() -> svc.getTenant(platform(), "ten_unknown")).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    // ---- impersonation -------------------------------------------------------------------------------------------------------
    @Test
    void impersonationNeedsReasonMfaAndABoundedTtl() {
        provision("ten_i0", "MIN-I-0", 1);
        assertThat(fail(() -> svc.startImpersonation(platformNoMfa(), "ten_i0", "customer asked for help", 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.startImpersonation(platform(), "ten_i0", null, 10)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.startImpersonation(platform(), "ten_i0", "short", 10)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.startImpersonation(platform(), "ten_i0", "          ", 10)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.startImpersonation(platform(), "ten_i0", "customer asked for help", 0)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.startImpersonation(platform(), "ten_i0", "customer asked for help", 121)).kind()).isEqualTo(Kind.INVALID);   // rejected, never clamped
        assertThat(fail(() -> svc.startImpersonation(platform(), "ten_cp", "customer asked for help", 10)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.startImpersonation(platform(), "ten_unknown", "customer asked for help", 10)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(owner.queryForObject("select count(*) from platform.cp_impersonation_sessions where target_tenant_id = 'ten_i0'", Integer.class)).isZero();
    }

    @Test
    void impersonationWritesBothAuditChainsExpiresAndCanBeEnded() {
        provision("ten_i1", "MIN-I-1", 1);
        Grant g = svc.startImpersonation(platform(), "ten_i1", "investigating ticket 4711", 15);
        assertThat(g.expiresAt()).isEqualTo(g.startedAt().plus(Duration.ofMinutes(15)));
        // platform chain (CLINICAL_ACCESS) and the TARGET tenant's own chain (IMPERSONATE_TENANT), both attributed to the real administrator
        var plat = audit.list(other("saas_admin"), Chain.PLATFORM, "CLINICAL_ACCESS", null, null, null, null, 50).items().stream().filter(x -> x.details().contains(g.sessionId())).findFirst().orElseThrow();
        assertThat(plat.actorId()).isEqualTo("u-platform");
        assertThat(plat.details()).contains("ten_i1").contains("investigating ticket 4711");
        var tenantSide = audit.list(tenantAdmin("ten_i1"), Chain.TENANT, "IMPERSONATE_TENANT", null, null, null, null, 50).items();
        assertThat(tenantSide).hasSize(1);
        assertThat(tenantSide.get(0).actorId()).isEqualTo("u-platform");
        assertThat(tenantSide.get(0).entityId()).isEqualTo(g.sessionId());
        assertThat(tenantSide.get(0).details()).contains("investigating ticket 4711");
        assertThat(audit.verify(tenantAdmin("ten_i1"), Chain.TENANT).intact()).isTrue();
        assertThat(audit.verify(other("saas_admin"), Chain.PLATFORM).intact()).isTrue();
        // an active session resolves to the target tenant context, attributed to the administrator
        TenantContext eff = svc.resolveImpersonation(platform(), g.sessionId());
        assertThat(eff.tenantId()).isEqualTo("ten_i1");
        assertThat(eff.actorId()).isEqualTo("u-platform");
        assertThat(eff.roles()).isEqualTo(ImpersonationPolicy.PLACEHOLDER.grantedRoles());
        // the session belongs to its administrator only
        var otherAdmin = new TenantContext("ten_cp", Set.of("*"), "u-platform-2", Set.of("platform_admin"), true);
        assertThat(fail(() -> svc.resolveImpersonation(otherAdmin, g.sessionId())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.endImpersonation(otherAdmin, g.sessionId())).kind()).isEqualTo(Kind.NOT_FOUND);
        // expiry: one second before is fine, at expiry it fails closed
        NOW.set(g.expiresAt().minusSeconds(1));
        assertThat(svc.resolveImpersonation(platform(), g.sessionId()).tenantId()).isEqualTo("ten_i1");
        NOW.set(g.expiresAt());
        assertThat(fail(() -> svc.resolveImpersonation(platform(), g.sessionId())).kind()).isEqualTo(Kind.FORBIDDEN);
        // explicit end audits once and is idempotent
        NOW.set(g.startedAt().plusSeconds(60));
        Grant g2 = svc.startImpersonation(platform(), "ten_i1", "second support visit today", null);
        assertThat(g2.expiresAt()).isEqualTo(g2.startedAt().plus(Duration.ofMinutes(ImpersonationPolicy.PLACEHOLDER.defaultMinutes())));
        svc.endImpersonation(platform(), g2.sessionId());
        svc.endImpersonation(platform(), g2.sessionId());
        assertThat(fail(() -> svc.resolveImpersonation(platform(), g2.sessionId())).kind()).isEqualTo(Kind.FORBIDDEN);
        long endings = audit.list(other("saas_admin"), Chain.PLATFORM, "CLINICAL_ACCESS", null, null, null, null, 200).items().stream().filter(x -> x.details().contains(g2.sessionId()) && x.details().contains("ended")).count();
        assertThat(endings).isEqualTo(1);
        assertThat(fail(() -> svc.resolveImpersonation(platform(), "not-a-uuid")).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void theDatabaseItselfRefusesLongOrMutableSessionsAndAuditFailureLeavesNoLiveSession() {
        provision("ten_i2", "MIN-I-2", 1);
        // no code path can create a session longer than 8 hours, even bypassing the service
        assertThatThrownBy(() -> tx.execute(platform(), () -> {
            repo.bindActor("u-platform");
            return repo.startImpersonation(java.util.UUID.randomUUID().toString(), "ten_i2", "a perfectly good reason", NOW.get(), NOW.get().plus(Duration.ofHours(9)));
        })).hasStackTraceContaining("cp_imp_expiry");
        assertThatThrownBy(() -> tx.execute(platform(), () -> {
            repo.bindActor("u-platform");
            return repo.startImpersonation(java.util.UUID.randomUUID().toString(), "ten_i2", "too short", NOW.get(), NOW.get().plusSeconds(60));
        })).hasStackTraceContaining("violates check constraint");
        // sessions and their reason/expiry cannot be edited or deleted (as the definer role)
        Grant g = svc.startImpersonation(platform(), "ten_i2", "a perfectly good reason", 5);
        assertThatThrownBy(() -> owner.update("update platform.cp_impersonation_sessions set expires_at = expires_at + interval '1 hour' where session_id = ?::uuid", g.sessionId())).hasStackTraceContaining("immutable");
        assertThatThrownBy(() -> owner.update("delete from platform.cp_impersonation_sessions where session_id = ?::uuid", g.sessionId())).hasStackTraceContaining("never deleted");
        // an audit failure makes the whole start fail: a failing AuditTrail leaves no session behind
        var broken = new ControlPlaneService(tx, repo, new com.opeshealth.governance.application.AuditTrail() {
            @Override public com.opeshealth.governance.domain.AuditEntries.Entry record(TenantContext c, String f, String a, String e, String d, com.opeshealth.governance.domain.AuditEntries.Status s) { throw new IllegalStateException("down"); }
            @Override public com.opeshealth.governance.domain.AuditEntries.Entry recordPlatform(TenantContext c, String a, String f, String n, String d) { throw new IllegalStateException("down"); }
        }, CLOCK, ImpersonationPolicy.PLACEHOLDER);
        int before = owner.queryForObject("select count(*) from platform.cp_impersonation_sessions", Integer.class);
        assertThatThrownBy(() -> broken.startImpersonation(platform(), "ten_i2", "audit must be present", 5)).isInstanceOf(IllegalStateException.class);
        assertThat(owner.queryForObject("select count(*) from platform.cp_impersonation_sessions", Integer.class)).isEqualTo(before);
    }

    @Test
    void ifTheTenantSideAuditFailsTheSessionIsEndedImmediately() {
        provision("ten_i3", "MIN-I-3", 1);
        var tenantSideBroken = new ControlPlaneService(tx, repo, new com.opeshealth.governance.application.AuditTrail() {
            @Override public com.opeshealth.governance.domain.AuditEntries.Entry record(TenantContext c, String f, String a, String e, String d, com.opeshealth.governance.domain.AuditEntries.Status s) { throw new IllegalStateException("down"); }
            @Override public com.opeshealth.governance.domain.AuditEntries.Entry recordPlatform(TenantContext c, String a, String f, String n, String d) { return audit.recordPlatform(c, a, f, n, d); }
        }, CLOCK, ImpersonationPolicy.PLACEHOLDER);
        assertThat(fail(() -> tenantSideBroken.startImpersonation(platform(), "ten_i3", "support with broken tenant audit", 5)).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(owner.queryForObject("select count(*) from platform.cp_impersonation_sessions where target_tenant_id = 'ten_i3' and ended_at is null", Integer.class)).isZero();
        assertThat(owner.queryForObject("select count(*) from platform.cp_impersonation_sessions where target_tenant_id = 'ten_i3' and ended_at is not null", Integer.class)).isEqualTo(1);
    }

    // ---- HTTP ----------------------------------------------------------------------------------------------------------------
    @Test
    void httpFlagOffIs404RoleIs403AndTheHappyPathWorks() throws Exception {
        TenantContextHolder.set(new TenantContext("ten_x", Set.of("*"), "u-platform", Set.of("platform_admin"), true));   // flag off for ten_x
        mvc.perform(get("/api/v1/platform/control-plane/tenants")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/platform/control-plane/metrics")).andExpect(status().isNotFound());
        TenantContextHolder.set(other("admin"));
        mvc.perform(get("/api/v1/platform/control-plane/tenants")).andExpect(status().isForbidden());
        TenantContextHolder.set(platform());
        mvc.perform(get("/api/v1/platform/control-plane/tenants?limit=3")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/platform/control-plane/plans")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/platform/control-plane/tenants").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tenantId\":\"ten_http\",\"displayName\":\"Http\",\"minsanteCode\":\"MIN-HTTP\",\"category\":\"District Hospital\",\"region\":\"R\",\"district\":\"D\",\"address\":\"A\","
                        + "\"adminEmail\":\"a@example.invalid\",\"adminName\":\"A\",\"bedCapacity\":10,\"planId\":\"district-hospital-tier\",\"monthlyFeeXaf\":1000,\"billingCycle\":\"monthly\"}")).andExpect(status().isCreated());
        mvc.perform(post("/api/v1/platform/control-plane/tenants").contentType(MediaType.APPLICATION_JSON).content("{\"tenantId\":\"BAD ID\"}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/platform/control-plane/tenants/ten_http/subscription").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"suspended\"}")).andExpect(status().isOk());
        var res = mvc.perform(post("/api/v1/platform/control-plane/tenants/ten_http/impersonations").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"customer ticket 99 assistance\",\"ttlMinutes\":5}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(res).contains("sessionId").contains("expiresAt").doesNotContain("password").doesNotContain("secret");
        mvc.perform(post("/api/v1/platform/control-plane/tenants/ten_http/impersonations").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/platform/control-plane/impersonations/not-a-uuid/end")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/platform/control-plane/metrics")).andExpect(status().isOk());
    }

    @Test
    void controlPlaneRoutesBelongToNoApiProductSoNoApiKeyCanReachThem() {
        for (String p : List.of("/api/v1/platform/control-plane/tenants", "/api/v1/platform/control-plane/tenants/x/impersonations", "/api/v1/platform/control-plane/metrics",
                "/api/v1/platform/control-plane/plans", "/api/v1/platform/control-plane/impersonations/x/end"))
            assertThat(ApiProducts.productFor(p)).as(p).isEmpty();
    }
}
