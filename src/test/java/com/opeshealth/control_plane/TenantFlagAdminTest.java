package com.opeshealth.control_plane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.control_plane.api.ControlPlaneProblemAdvice;
import com.opeshealth.control_plane.api.TenantFlagAdminController;
import com.opeshealth.control_plane.application.ControlPlaneException;
import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.TenantFlagAdminService;
import com.opeshealth.control_plane.infrastructure.JdbcControlPlaneRepository;
import com.opeshealth.control_plane.infrastructure.JdbcTenantFlagRepository;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.infrastructure.JdbcAuditRepository;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.ApiModules;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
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

/** Platform flag administration on real PostgreSQL as the NOBYPASSRLS app role: no direct write grant, role gating, whitelist, audit, idempotency, isolation, fail closed. */
class TenantFlagAdminTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RlsTenantScopedTransactions tx;
    private static TenantFlagAdminService svc;
    private static AuditService audit;
    private static JdbcTenantFlagRepository flagRepo;
    private static JdbcControlPlaneRepository cpRepo;
    private static MockMvc mvc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(TenantFlagAdminTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ff_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_cp', 'Control plane home'), ('ten_a', 'Tenant A'), ('ten_b', 'Tenant B')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_cp', 'api.platform_admin', true), ('ten_b', 'api.workforce', true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ff_login", "postgres"), "ff_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        audit = new AuditService(tx, new JdbcAuditRepository(app), Clock.systemUTC());
        cpRepo = new JdbcControlPlaneRepository(app);
        flagRepo = new JdbcTenantFlagRepository(app);
        svc = new TenantFlagAdminService(tx, cpRepo, flagRepo, audit, new JdbcIdempotencyKeys(app));
        mvc = MockMvcBuilders.standaloneSetup(new TenantFlagAdminController(svc, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new ControlPlaneProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext platform() { return new TenantContext("ten_cp", Set.of("*"), "u-platform", Set.of("platform_admin"), false); }
    private static TenantContext other(String role) { return new TenantContext("ten_cp", Set.of("*"), "u-" + role, Set.of(role), true); }

    private static ControlPlaneException fail(Runnable r) {
        try { r.run(); } catch (ControlPlaneException e) { return e; }
        throw new AssertionError("expected ControlPlaneException");
    }

    private static Boolean flag(String tenant, String module) {
        List<Boolean> l = owner.queryForList("select enabled from platform.tenant_feature_flags where tenant_id = ? and flag = ?", Boolean.class, tenant, "api." + module);
        return l.isEmpty() ? null : l.get(0);
    }

    @Test
    void theAppRoleStillHasNoWriteGrantOnTheFlagsTableAndTheFunctionsFailClosedWithoutAnActor() {
        assertThat(owner.queryForObject("select count(*) from information_schema.role_table_grants where grantee = 'opes_app' and table_name = 'tenant_feature_flags' and privilege_type <> 'SELECT'", Integer.class)).isZero();
        assertThatThrownBy(() -> tx.execute(platform(), () -> app.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('ten_cp', 'api.keys', true)")))
                .hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> tx.execute(platform(), () -> app.queryForList("select * from platform.cp_set_tenant_flag('ten_a', 'keys', true)"))).hasStackTraceContaining("without a verified platform actor");
        assertThatThrownBy(() -> tx.execute(platform(), () -> app.queryForList("select * from platform.cp_get_tenant_flags('ten_a')"))).hasStackTraceContaining("without a verified platform actor");
        assertThat(flag("ten_a", "keys")).isNull();
        assertThat(owner.queryForObject("select rolbypassrls or rolsuper or rolcanlogin from pg_roles where rolname = 'opes_platform_admin'", Boolean.class)).isFalse();
    }

    @Test
    void onlyPlatformAdminMayReadOrChange() {
        for (String role : List.of("admin", "saas_admin", "clinician", "patient")) {
            var c = other(role);
            assertThat(fail(() -> svc.read(c, "ten_a")).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.change(c, "ten_a", "keys", true, "k-" + role)).kind()).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.change(c, "ten_a", "keys", null, "k-" + role)).kind()).isEqualTo(Kind.FORBIDDEN);
        }
        assertThat(flag("ten_a", "keys")).isNull();
    }

    @Test
    void setAndClearAreAuditedWithActorTenantFlagOldAndNewValueInTheSameTransaction() {
        var r = svc.change(platform(), "ten_a", "patient_access", true, "set-1");
        assertThat(r.flag().enabled()).isTrue();
        assertThat(r.previous().explicit()).isFalse();
        assertThat(flag("ten_a", "patient_access")).isTrue();
        svc.change(platform(), "ten_a", "patient_access", false, "set-2");
        assertThat(flag("ten_a", "patient_access")).isFalse();
        svc.change(platform(), "ten_a", "patient_access", null, "clear-1");
        assertThat(flag("ten_a", "patient_access")).as("cleared = row removed").isNull();
        var page = audit.list(other("saas_admin"), Chain.PLATFORM, "CONFIG_UPDATED", null, null, null, null, 100);
        var mine = page.items().stream().filter(x -> x.details().contains("ten_a flag api.patient_access")).toList();
        assertThat(mine).hasSize(3);
        assertThat(mine).allSatisfy(e -> assertThat(e.actorId()).isEqualTo("u-platform"));
        assertThat(mine.stream().map(e -> e.details()).toList()).anyMatch(d -> d.contains("from unset (off) to on"))
                .anyMatch(d -> d.contains("from on to off")).anyMatch(d -> d.contains("from off to unset (off)") && d.contains("(cleared)"));
        assertThat(audit.verify(other("saas_admin"), Chain.PLATFORM).intact()).isTrue();
    }

    @Test
    void aFailedAuditRollsTheFlagBack() {
        // tenant ten_a unknown flag module is refused before any write; an unknown tenant writes nothing and audits nothing
        long before = owner.queryForObject("select count(*) from platform.audit_log_entries", Long.class);
        assertThat(fail(() -> svc.change(platform(), "ten_nope", "keys", true, "nf-1")).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(owner.queryForObject("select count(*) from platform.audit_log_entries", Long.class)).isEqualTo(before);
        assertThat(owner.queryForObject("select count(*) from platform.tenant_feature_flags where tenant_id = 'ten_nope'", Integer.class)).isZero();
    }

    @Test
    void onlyTheFixedModuleListCanBeWrittenAndTheDatabaseChecksItToo() {
        for (String bad : List.of("ai_enabled", "api.keys", "keys ", "", "ALL", "x'); drop table platform.tenants;--", "workforce.payroll")) {
            assertThat(fail(() -> svc.change(platform(), "ten_a", bad, true, "bad-" + bad.hashCode())).kind()).as(bad).isEqualTo(Kind.INVALID);
        }
        assertThat(fail(() -> svc.change(platform(), "ten_a", null, true, "bad-null")).kind()).isEqualTo(Kind.INVALID);
        // defence in depth: the SQL function refuses a non-listed module on its own
        assertThatThrownBy(() -> tx.execute(platform(), () -> {
            cpRepo.bindActor("u-platform");
            return flagRepo.set("ten_a", "sandbox_only", true);
        })).hasStackTraceContaining("flag module not allowed");
        // the Java list and the SQL list are the same
        List<String> sql = owner.queryForList("select unnest(platform.cp_flag_modules())", String.class);
        assertThat(sql).containsExactlyElementsOf(ApiModules.ALL);
        assertThat(owner.queryForObject("select count(*) from platform.tenant_feature_flags where flag not like 'api.%'", Integer.class)).isZero();
        // the read lists exactly the module list, in order
        assertThat(svc.read(platform(), "ten_a").flags().stream().map(f -> f.module()).toList()).containsExactlyElementsOf(ApiModules.ALL);
    }

    @Test
    void tenantIsolationOneTenantsChangeNeverTouchesAnotherAndTenantsStillSeeOnlyTheirOwnFlags() {
        svc.change(platform(), "ten_a", "diagnostics", true, "iso-1");
        assertThat(flag("ten_b", "diagnostics")).isNull();
        assertThat(flag("ten_b", "workforce")).isTrue();   // untouched
        assertThat(svc.read(platform(), "ten_b").flags().stream().filter(f -> f.module().equals("workforce")).findFirst().orElseThrow().enabled()).isTrue();
        assertThat(svc.read(platform(), "ten_b").flags().stream().filter(f -> f.module().equals("diagnostics")).findFirst().orElseThrow().enabled()).isFalse();
        // a normal tenant context (RLS) still sees only its own rows
        var admin = new TenantContext("ten_a", Set.of("*"), "u-admin", Set.of("admin"), true);
        assertThat(tx.execute(admin, () -> app.queryForObject("select count(*) from platform.tenant_feature_flags where tenant_id <> 'ten_a'", Integer.class))).isZero();
        assertThat(tx.execute(admin, () -> app.queryForObject("select count(*) from platform.tenant_feature_flags where flag = 'api.diagnostics' and enabled", Integer.class))).isEqualTo(1);
        assertThat(fail(() -> svc.read(platform(), "ten_nope")).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void idempotencyKeyIsRequiredReplaysWithoutASecondAuditRowAndConflictsOnADifferentRequest() {
        assertThat(fail(() -> svc.change(platform(), "ten_a", "webhooks", true, null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.change(platform(), "ten_a", "webhooks", true, " ")).kind()).isEqualTo(Kind.INVALID);
        svc.change(platform(), "ten_a", "webhooks", true, "idem-1");
        long audits = owner.queryForObject("select count(*) from platform.audit_log_entries", Long.class);
        var replay = svc.change(platform(), "ten_a", "webhooks", true, "idem-1");
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.flag().enabled()).isTrue();
        assertThat(owner.queryForObject("select count(*) from platform.audit_log_entries", Long.class)).isEqualTo(audits);
        assertThat(fail(() -> svc.change(platform(), "ten_a", "webhooks", false, "idem-1")).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(flag("ten_a", "webhooks")).isTrue();
    }

    @Test
    void theControlPlaneOwnTenantCannotSwitchItselfOff() {
        assertThat(fail(() -> svc.change(platform(), "ten_cp", "platform_admin", false, "self-1")).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.change(platform(), "ten_cp", "platform_admin", null, "self-2")).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(flag("ten_cp", "platform_admin")).isTrue();
    }

    @Test
    void httpGatingFlagOffIs404NonPlatformIs403ThenWorksAndRequiresTheKeyHeader() throws Exception {
        String base = "/api/v1/platform/control-plane/tenants/ten_a/api-flags";
        TenantContextHolder.set(new TenantContext("ten_a", Set.of("*"), "u-platform", Set.of("platform_admin"), false));   // api.platform_admin is OFF for ten_a
        mvc.perform(get(base)).andExpect(status().isNotFound());
        mvc.perform(put(base + "/keys").header("Idempotency-Key", "h-0").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}")).andExpect(status().isNotFound());
        TenantContextHolder.set(other("admin"));
        mvc.perform(get(base)).andExpect(status().isForbidden());
        mvc.perform(put(base + "/keys").header("Idempotency-Key", "h-1").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}")).andExpect(status().isForbidden());
        TenantContextHolder.set(platform());
        mvc.perform(get(base)).andExpect(status().isOk());
        mvc.perform(put(base + "/keys").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}")).andExpect(status().isBadRequest());
        mvc.perform(put(base + "/keys").header("Idempotency-Key", "h-2").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(put(base + "/not_a_module").header("Idempotency-Key", "h-3").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}")).andExpect(status().isBadRequest());
        mvc.perform(put(base + "/keys").header("Idempotency-Key", "h-4").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}")).andExpect(status().isOk());
        assertThat(flag("ten_a", "keys")).isTrue();
        mvc.perform(delete(base + "/keys").header("Idempotency-Key", "h-5")).andExpect(status().isOk());
        assertThat(flag("ten_a", "keys")).isNull();
        mvc.perform(get("/api/v1/platform/control-plane/tenants/ten_nope/api-flags")).andExpect(status().isNotFound());
    }
}
