package com.opeshealth.control_plane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.control_plane.api.ControlPlaneController;
import com.opeshealth.control_plane.api.ControlPlaneProblemAdvice;
import com.opeshealth.control_plane.application.ControlPlaneException;
import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.ControlPlaneService;
import com.opeshealth.control_plane.domain.ControlPlane.ImpersonationPolicy;
import com.opeshealth.control_plane.infrastructure.JdbcControlPlaneRepository;
import com.opeshealth.governance.application.AuditService;
import com.opeshealth.governance.infrastructure.JdbcAuditRepository;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * The counts-only cross-tenant observatory (V57000) on real PostgreSQL as the NOBYPASSRLS app role: platform_admin only, role before parameters, flag,
 * aggregate counts with no identifier or name in the response, one platform-audit entry per read, and no cross-tenant read for the app role itself.
 */
class MasterRecordCountsDbTest {
    private static final String PHI_NAME = "Jean-Baptiste Mbarga";
    private static final String AUDITED = "select count(*) from governance.audit_entry where tenant_id = 'ten_cp' and chain = 'platform' and action = 'CLINICAL_ACCESS'";
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RlsTenantScopedTransactions tx;
    private static ControlPlaneService svc;
    private static MockMvc mvc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(MasterRecordCountsDbTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE mr_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_cp', 'Control plane home'), ('ten_a', 'Tenant A'), ('ten_b', 'Tenant B')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_cp', 'api.platform_admin', true), ('ten_a', 'api.platform_admin', true)");
            String cols = "INSERT INTO patient_access.patient (tenant_id, id, facility_id, clinic_number, full_name, age_years, gender, phone, village, archived_at, archived_by) VALUES ";
            s.execute(cols + "('ten_a', 'pat-secret-1', 'fac_a1', 'C1', '" + PHI_NAME + "', 40, 'male', '600', 'V', NULL, NULL),"
                    + "('ten_a', 'pat-secret-2', 'fac_a1', 'C2', 'Second Person', 30, 'female', '601', 'V', NULL, NULL),"
                    + "('ten_a', 'pat-secret-3', 'fac_a1', 'C3', 'Archived Person', 30, 'female', '602', 'V', now(), 'u'),"
                    + "('ten_a', 'pat-secret-4', NULL, 'C4', 'No Facility', 30, 'female', '603', 'V', NULL, NULL),"
                    + "('ten_b', 'pat-secret-5', 'fac_b1', 'C1', 'Other Tenant', 30, 'female', '604', 'V', NULL, NULL)");
            s.execute("INSERT INTO orders_medication.prescriptions (tenant_id, id, facility_id, data) VALUES ('ten_a', 'rx-secret-1', 'fac_a1', '{\"drug\":\"secretdrug\"}')");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("mr_login", "postgres"), "mr_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        AuditService audit = new AuditService(tx, new JdbcAuditRepository(app), Clock.systemUTC());
        svc = new ControlPlaneService(tx, new JdbcControlPlaneRepository(app), audit, Clock.systemUTC(), new ImpersonationPolicy(10, 30, 120, Set.of("admin")));
        mvc = MockMvcBuilders.standaloneSetup(new ControlPlaneController(svc, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new ControlPlaneProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext platform() { return new TenantContext("ten_cp", Set.of("*"), "u-platform", Set.of("platform_admin"), false); }

    private static String call(TenantContext who, String url, int expected) throws Exception {
        TenantContextHolder.set(who);
        try {
            return mvc.perform(get(url)).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        } finally {
            TenantContextHolder.clear();
        }
    }

    private static int audited() { return owner.queryForObject(AUDITED, Integer.class); }

    @Test
    void countsPerTenantFacilityAndKindWithNoIdentifierAndOneAuditEntryPerRead() throws Exception {
        int before = audited();
        var all = svc.masterRecords(platform(), null, null);
        assertThat(all.scope()).isEqualTo("all_tenants");
        assertThat(all.totals()).containsEntry("patients", 4L).containsEntry("prescriptions", 1L).containsEntry("encounters", 0L).containsEntry("lab_orders", 0L).containsEntry("admissions", 0L);
        assertThat(all.items()).extracting(i -> i.tenantId() + "|" + i.facilityId() + "|" + i.kind() + "|" + i.count())
                .containsExactly("ten_a|null|patients|1", "ten_a|fac_a1|patients|2", "ten_a|fac_a1|prescriptions|1", "ten_b|fac_b1|patients|1");
        assertThat(svc.masterRecords(platform(), "ten_b", null).totals()).containsEntry("patients", 1L).containsEntry("prescriptions", 0L);
        var fac = svc.masterRecords(platform(), "ten_a", "fac_a1");
        assertThat(fac.scope()).isEqualTo("facility");
        assertThat(fac.totals()).containsEntry("patients", 2L).containsEntry("prescriptions", 1L);
        assertThat(svc.masterRecords(platform(), "ten_b", "fac_a1").items()).as("a facility of another tenant matches nothing").isEmpty();
        assertThat(audited()).isEqualTo(before + 4);
        String json = call(platform(), "/api/v1/platform/control-plane/master-records", 200);
        assertThat(json).contains("\"patients\":4").doesNotContain(PHI_NAME).doesNotContain("pat-secret").doesNotContain("rx-secret").doesNotContain("secretdrug").doesNotContain("Person");
        assertThat(audited()).isEqualTo(before + 5);
        var entry = owner.queryForMap("select actor_id, details from governance.audit_entry where tenant_id = 'ten_cp' and chain = 'platform' and action = 'CLINICAL_ACCESS' order by seq desc limit 1");
        assertThat(entry).containsEntry("actor_id", "u-platform");
        assertThat((String) entry.get("details")).contains("all_tenants").contains("counts only");
    }

    @Test
    void parametersAreValidatedAfterTheRoleAndARefusedReadIsNotAnswered() throws Exception {
        int before = audited();
        call(platform(), "/api/v1/platform/control-plane/master-records?facilityId=fac_a1", 400);
        call(platform(), "/api/v1/platform/control-plane/master-records?tenantId=BAD%20ID", 400);
        call(platform(), "/api/v1/platform/control-plane/master-records?tenantId=ten_missing", 404);
        for (String role : List.of("admin", "saas_admin", "clinician", "system")) {
            var c = new TenantContext("ten_a", Set.of("*"), "u-" + role, Set.of(role), true);
            assertThat(fail(() -> svc.masterRecords(c, null, null)).kind()).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(fail(() -> svc.masterRecords(c, "ten_a", null)).kind()).as(role + " own tenant too").isEqualTo(Kind.FORBIDDEN);
            call(c, "/api/v1/platform/control-plane/master-records", 403);
            call(c, "/api/v1/platform/control-plane/master-records?tenantId=ten_b", 403);
            call(c, "/api/v1/platform/control-plane/master-records?tenantId=BAD%20ID", 403);     // role before parameter validation
            call(c, "/api/v1/platform/control-plane/master-records?facilityId=fac_a1", 403);
            call(c, "/api/v1/platform/control-plane/master-records?tenantId=ten_missing", 403);  // and before the tenant lookup
        }
        // tenant B has no api.platform_admin flag: 404 for everyone
        call(new TenantContext("ten_b", Set.of("*"), "u-b", Set.of("platform_admin"), true), "/api/v1/platform/control-plane/master-records", 404);
        assertThat(audited()).as("no result, no CLINICAL_ACCESS entry").isEqualTo(before);
    }

    @Test
    void theAppRoleGainedNoCrossTenantReadAndTheFunctionFailsClosedWithoutThePlatformActor() {
        var a = new TenantContext("ten_a", Set.of("*"), "u-a", Set.of("admin"), true);
        assertThat(tx.execute(a, () -> app.queryForObject("select count(*) from patient_access.patient where tenant_id = 'ten_b'", Integer.class))).isZero();
        assertThat(tx.execute(a, () -> app.queryForObject("select count(*) from patient_access.patient", Integer.class))).isEqualTo(4);   // own rows only (archived included)
        assertThatThrownBy(() -> tx.execute(a, () -> app.queryForList("select * from platform.cp_master_record_counts(NULL, NULL)"))).hasStackTraceContaining("without a verified platform actor");
        assertThatThrownBy(() -> tx.execute(a, () -> app.queryForList("select * from platform.cp_master_record_counts('ten_b', NULL)"))).hasStackTraceContaining("without a verified platform actor");
        // the definer role cannot log in, cannot bypass RLS, and holds SELECT only on the five counted tables outside the platform schema
        assertThat(owner.queryForMap("select rolcanlogin, rolbypassrls, rolsuper from pg_roles where rolname = 'opes_platform_admin'"))
                .containsEntry("rolcanlogin", false).containsEntry("rolbypassrls", false).containsEntry("rolsuper", false);
        assertThat(owner.queryForList("select table_schema || '.' || table_name || ':' || privilege_type from information_schema.role_table_grants "
                + "where grantee = 'opes_platform_admin' and table_schema <> 'platform' order by 1", String.class))
                .containsExactly("diagnostics.lab_order:SELECT", "inpatient_acute.admission:SELECT", "orders_medication.prescriptions:SELECT", "outpatient_clinical.encounter:SELECT",
                        "patient_access.patient:SELECT");
        assertThat(owner.queryForObject("select count(*) from pg_proc p join pg_namespace n on n.oid = p.pronamespace where n.nspname = 'platform' and p.proname = 'cp_master_record_counts' "
                + "and has_function_privilege('public', p.oid, 'EXECUTE')", Integer.class)).isZero();
    }

    private static ControlPlaneException fail(org.assertj.core.api.ThrowableAssert.ThrowingCallable c) {
        try {
            c.call();
        } catch (ControlPlaneException e) {
            return e;
        } catch (Throwable t) {
            throw new AssertionError(t);
        }
        throw new AssertionError("expected a ControlPlaneException");
    }
}
