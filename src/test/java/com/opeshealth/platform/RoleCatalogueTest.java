package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.api.RoleProblemAdvice;
import com.opeshealth.platform.api.RolesController;
import com.opeshealth.platform.application.LegacyRoleAdapter;
import com.opeshealth.platform.application.RoleCatalogueService;
import com.opeshealth.platform.application.RoleException;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.RoleCatalogueDefaults;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcRoleRepository;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Role + permission catalogue on real PostgreSQL as the NOBYPASSRLS app role: TypeScript parity, RLS, escalation, history immutability, legacy compatibility, HTTP. */
class RoleCatalogueTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RoleCatalogueService service;
    private static MockMvc mvc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(RoleCatalogueTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rc_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_r' || g, 'R' || g FROM generate_series(1, 7) g");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rc_login", "postgres"), "rc_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var trail = new com.opeshealth.governance.application.AuditService(tx, new com.opeshealth.governance.infrastructure.JdbcAuditRepository(app), Clock.systemUTC());
        service = new RoleCatalogueService(tx, new JdbcRoleRepository(app), Clock.systemUTC(), new com.opeshealth.governance.infrastructure.audit.GovernanceAuditRecorder(trail));
        mvc = MockMvcBuilders.standaloneSetup(new RolesController(service)).setControllerAdvice(new RoleProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String actor, String... roles) { return new TenantContext(tenant, Set.of("*"), actor, Set.of(roles), true); }

    // ---- TypeScript parity -------------------------------------------------------------------------------------------------------------

    @Test
    void matrixMatchesTheTypeScriptSource() throws Exception {
        String ts = Files.readString(Path.of("src/db/enterpriseFacilityData.ts"));
        String block = ts.substring(ts.indexOf("export const INITIAL_RBAC_ROLES"));
        Map<String, Map<String, Boolean>> parsed = new LinkedHashMap<>();
        Matcher roleM = Pattern.compile("roleKey: '([a-z_]+)'").matcher(block);
        List<int[]> spans = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        while (roleM.find()) { keys.add(roleM.group(1)); spans.add(new int[] {roleM.start()}); }
        for (int i = 0; i < keys.size(); i++) {
            int end = i + 1 < keys.size() ? spans.get(i + 1)[0] : block.length();
            Matcher p = Pattern.compile("code: '([A-Za-z_]+)', label: '([^']+)', allowed: (true|false)").matcher(block.substring(spans.get(i)[0], end));
            Map<String, Boolean> perms = new LinkedHashMap<>();
            while (p.find()) {
                perms.put(p.group(1), Boolean.parseBoolean(p.group(3)));
                assertThat(RoleCatalogueDefaults.MATRIX_PERMISSIONS.stream().filter(d -> d.code().equals(p.group(1))).findFirst().orElseThrow().label()).isEqualTo(p.group(2));
            }
            parsed.put(keys.get(i), perms);
        }
        assertThat(parsed.keySet()).containsExactlyElementsOf(RoleCatalogueDefaults.ROLES.stream().map(RoleCatalogueDefaults.RoleDef::roleKey).toList());
        for (var r : RoleCatalogueDefaults.ROLES) {
            assertThat(parsed.get(r.roleKey()).keySet()).containsExactlyElementsOf(RoleCatalogueDefaults.MATRIX_PERMISSIONS.stream().map(RoleCatalogueDefaults.PermissionDef::code).toList());
            Set<String> allowed = new LinkedHashSet<>();
            parsed.get(r.roleKey()).forEach((k, v) -> { if (v) allowed.add(k); });
            assertThat(r.allowed()).as(r.roleKey()).isEqualTo(allowed);
        }
        Matcher names = Pattern.compile("name: '([^']+)',\\s*badge: '([^']+)'").matcher(block);
        int n = 0;
        while (names.find()) {
            assertThat(RoleCatalogueDefaults.ROLES.get(n).name()).isEqualTo(names.group(1));
            assertThat(RoleCatalogueDefaults.ROLES.get(n).badge()).isEqualTo(names.group(2));
            n++;
        }
        assertThat(n).isEqualTo(6);
    }

    @Test
    void serverPermissionsAndRoleMapMatchTheTypeScriptSource() throws Exception {
        String auth = Files.readString(Path.of("src/middleware/auth.ts"));
        String block = auth.substring(auth.indexOf("ROLE_DEFAULT_PERMISSIONS"), auth.indexOf("};", auth.indexOf("ROLE_DEFAULT_PERMISSIONS")));
        Matcher m = Pattern.compile("(\\w+): \\[([^\\]]*)\\]").matcher(block);
        Map<String, Set<String>> parsed = new LinkedHashMap<>();
        while (m.find()) {
            Set<String> s = new LinkedHashSet<>();
            for (String p : m.group(2).split(",")) if (!p.isBlank()) s.add(p.trim().replace("'", ""));
            parsed.put(m.group(1), s);
        }
        assertThat(parsed).isEqualTo(RoleCatalogueDefaults.SERVER_PERMISSIONS);
        String eng = Files.readString(Path.of("src/db/offlineSqlEngine.ts"));
        assertThat(eng).contains("saas_admin: 'super_admin'").contains("admin: 'facility_director'").contains("'triage_nurse' : 'senior_doctor'");
        assertThat(RoleCatalogueDefaults.MATRIX_ROLE_OF_JWT_ROLE).containsEntry("saas_admin", "super_admin").containsEntry("admin", "facility_director").containsEntry("clinician", "senior_doctor");
    }

    // ---- seeding and tenant isolation (RLS read AND write) -----------------------------------------------------------------------------

    @Test
    void seedsTheTypeScriptDefaultsPerTenantAndIsolatesTenants() {
        var a = service.listRoles(ctx("ten_r1", "adm1", "admin"));
        assertThat(a).hasSize(6);
        assertThat(a.get(0).roleKey()).isEqualTo("super_admin");
        assertThat(a.get(0).permissions()).hasSize(7).allMatch(p -> p.allowed());
        // a change in tenant 1 is invisible in tenant 2
        service.setPermission(ctx("ten_r1", "adm1", "admin"), "senior_doctor", "clinical_consult", false, "test");
        var b = service.listRoles(ctx("ten_r2", "adm2", "admin"));
        assertThat(b.stream().filter(r -> r.roleKey().equals("senior_doctor")).findFirst().orElseThrow().permissions().stream().filter(p -> p.code().equals("clinical_consult")).findFirst().orElseThrow().allowed()).isTrue();
        // raw RLS: the app role sees only its tenant and cannot write another tenant's rows
        assertThat(inTenant("ten_r2", () -> app.queryForObject("select count(*) from platform.roles", Integer.class))).isEqualTo(6);
        assertThat(inTenant("ten_r2", () -> app.queryForObject("select count(*) from platform.roles where tenant_id = 'ten_r1'", Integer.class))).isZero();
        assertThat(inTenant("ten_r2", () -> app.update("update platform.role_permissions set allowed = false where tenant_id = 'ten_r1'"))).isZero();
        assertThatThrownBy(() -> inTenant("ten_r2", () -> app.update("insert into platform.role_assignment_events (event_id, tenant_id, subject_id, role_key, action, actor_id, occurred_at) "
                + "values (gen_random_uuid(), 'ten_r1', 'x', 'cashier', 'grant', 'y', now())"))).rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> inTenant("ten_r2", () -> app.update("insert into platform.roles (tenant_id, role_key, name, badge, description, sort_order, created_at) values ('ten_r1','x_role','n','b','d',9,now())")))
                .rootCause().hasMessageContaining("row-level security");
        assertThat(app.queryForObject("select count(*) from platform.roles", Integer.class)).isZero(); // no tenant bound: nothing visible
    }

    private static <T> T inTenant(String tenant, java.util.function.Supplier<T> w) {
        var ds = (DriverManagerDataSource) app.getDataSource();
        return new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app).execute(ctx(tenant, "t", "admin"), w);
    }

    // ---- escalation ---------------------------------------------------------------------------------------------------------------------

    @Test
    void anAdminCannotGrantARoleItDoesNotHoldOrDominate() {
        var admin = ctx("ten_r1", "dir1", "admin"); // facility_director: lacks manage_tenants and dispense_pharmacy
        assertThatThrownBy(() -> service.grantRole(admin, "someone", "super_admin", null)).isInstanceOf(RoleException.class).hasMessageContaining("do not hold");
        assertThatThrownBy(() -> service.grantRole(admin, "dir1", "super_admin", null)).isInstanceOf(RoleException.class);
        assertThatThrownBy(() -> service.grantRole(admin, "someone", "pharmacist", null)).isInstanceOf(RoleException.class);
        // held / dominated roles are fine
        assertThat(service.grantRole(admin, "nurse1", "facility_director", "peer")).containsExactly("facility_director");
        assertThat(service.grantRole(admin, "nurse1", "triage_nurse", null)).containsExactly("facility_director", "triage_nurse");
        assertThat(service.grantRole(admin, "nurse1", "triage_nurse", null)).containsExactly("facility_director", "triage_nurse"); // idempotent
        // the super administrator can hand out everything
        var sup = ctx("ten_r1", "sup1", "admin", "saas_admin");
        assertThat(service.grantRole(sup, "ph1", "pharmacist", null)).containsExactly("pharmacist");
        // and a delegated holder of the pharmacist role may then hand it on only if also admin
        var delegatedAdmin = ctx("ten_r1", "ph1", "admin");
        assertThat(service.grantRole(delegatedAdmin, "ph2", "pharmacist", null)).containsExactly("pharmacist");
        assertThat(service.grantRole(delegatedAdmin, "ph2", "pharmacist", null)).containsExactly("pharmacist");
        assertThat(service.effectivePermissions(delegatedAdmin)).contains("dispense_pharmacy");
        // assignment never grants anything to someone else's checks until it is theirs
        assertThat(service.effectivePermissions(ctx("ten_r1", "ph2", "clinician"))).contains("dispense_pharmacy");
        assertThat(service.effectivePermissions(ctx("ten_r2", "ph2", "clinician"))).doesNotContain("dispense_pharmacy"); // other tenant
    }

    @Test
    void permissionsCanOnlyBeSwitchedOnByAHolderAndRolesOnlyManagedByAHolderOrDominator() {
        var admin = ctx("ten_r1", "dir1", "admin");
        assertThatThrownBy(() -> service.setPermission(admin, "senior_doctor", "dispense_pharmacy", true, null)).hasMessageContaining("do not hold");
        assertThatThrownBy(() -> service.setPermission(admin, "super_admin", "clinical_consult", false, null)).hasMessageContaining("do not hold");
        assertThatThrownBy(() -> service.setPermission(admin, "senior_doctor", "nope", true, null)).isInstanceOf(RoleException.class);
        assertThatThrownBy(() -> service.setPermission(admin, "nope", "manage_hr", true, null)).isInstanceOf(RoleException.class);
        assertThatThrownBy(() -> service.setPermission(ctx("ten_r1", "c1", "clinician"), "senior_doctor", "clinical_consult", false, null)).hasMessageContaining("not permitted");
        assertThatThrownBy(() -> service.listRoles(ctx("ten_r1", "p1", "patient"))).isInstanceOf(RoleException.class);
        assertThatThrownBy(() -> service.listRoles(ctx("ten_r1", "s1", "saas_admin"))).as("saas_admin alone is not a tenant admin").isInstanceOf(RoleException.class);
        service.setPermission(admin, "senior_doctor", "manage_hr", true, "allowed: director holds it");
        assertThat(service.effectivePermissions(ctx("ten_r1", "doc", "clinician"))).contains("manage_hr"); // clinician maps to senior_doctor
        service.setPermission(admin, "senior_doctor", "manage_hr", false, null);
        assertThat(service.effectivePermissions(ctx("ten_r1", "doc", "clinician"))).doesNotContain("manage_hr");
    }

    // ---- history is append-only ----------------------------------------------------------------------------------------------------------

    @Test
    void assignmentAndPermissionHistoryIsAppendOnly() {
        var sup = ctx("ten_r3", "sup", "admin", "saas_admin");
        service.grantRole(sup, "u1", "cashier", "start");
        service.revokeRole(sup, "u1", "cashier", "left");
        service.revokeRole(sup, "u1", "cashier", "again"); // no-op, writes nothing
        service.grantRole(sup, "u1", "cashier", "back");
        assertThat(service.activeAssignments(sup, "u1")).containsExactly("cashier");
        var h = service.assignmentHistory(sup, "u1", null, 50);
        assertThat(h).extracting(e -> e.action()).containsExactly("grant", "revoke", "grant"); // newest first
        service.setPermission(sup, "cashier", "manage_hr", true, "x");
        service.setPermission(sup, "cashier", "manage_hr", true, "no-op");
        assertThat(service.permissionHistory(sup, "cashier", 50)).hasSize(1);
        for (String sql : List.of("update platform.role_assignment_events set action = 'grant'", "delete from platform.role_assignment_events",
                "update platform.role_permission_events set allowed = false", "delete from platform.role_permission_events"))
            assertThatThrownBy(() -> inTenant("ten_r3", () -> app.update(sql))).as(sql).isInstanceOf(Exception.class);
        // even the table owner cannot rewrite history (trigger), and the app role has no UPDATE/DELETE privilege at all
        assertThatThrownBy(() -> owner.update("delete from platform.role_assignment_events")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> owner.update("update platform.role_permission_events set reason = 'x'")).hasMessageContaining("append-only");
        assertThat(owner.queryForObject("select count(*) from information_schema.role_table_grants where grantee = 'opes_app' and table_name in ('role_assignment_events','role_permission_events','roles') "
                + "and privilege_type in ('UPDATE','DELETE','TRUNCATE')", Integer.class)).isZero();
        assertThat(owner.queryForObject("select count(*) from information_schema.role_table_grants where grantee = 'opes_app' and table_name = 'role_permissions' and privilege_type = 'DELETE'", Integer.class)).isZero();
    }

    @Test
    void everyEffectivePermissionChangeIsAlsoOnTheGovernanceChainAndRefusedOrNoOpChangesAreNot() {
        var admin = ctx("ten_r7", "adm7", "admin");
        String q = "select count(*) from governance.audit_entry where tenant_id = 'ten_r7' and chain = 'tenant' and action = 'UPDATE_RBAC'";
        service.listRoles(admin);
        service.setPermission(admin, "senior_doctor", "manage_hr", true, "Patient X reason text");           // unconditional (deprecated path)
        service.setPermission(admin, "senior_doctor", "manage_hr", true, "no-op");                           // no change: no event, no chain entry
        String etag = service.listRoles(admin).stream().filter(v -> v.roleKey().equals("senior_doctor")).findFirst().orElseThrow().etag();
        service.setPermission(admin, "senior_doctor", "manage_hr", false, null, etag);                        // conditional
        assertThatThrownBy(() -> service.setPermission(admin, "senior_doctor", "manage_hr", true, null, "\"stale\"")).isInstanceOf(RoleException.class);
        assertThatThrownBy(() -> service.setPermission(ctx("ten_r7", "c7", "clinician"), "senior_doctor", "clinical_consult", false, null)).isInstanceOf(RoleException.class);
        assertThat(owner.queryForObject(q, Integer.class)).isEqualTo(2);
        var rows = owner.queryForList("select actor_id, entity_id, details, status from governance.audit_entry where tenant_id = 'ten_r7' and chain = 'tenant' and action = 'UPDATE_RBAC' order by seq");
        assertThat(rows.get(0)).containsEntry("actor_id", "adm7").containsEntry("entity_id", "senior_doctor").containsEntry("status", "success");
        assertThat((String) rows.get(0).get("details")).contains("manage_hr granted").contains("no If-Match, deprecated").doesNotContain("Patient X");
        assertThat((String) rows.get(1).get("details")).contains("manage_hr revoked").contains("(If-Match)");
    }

    // ---- compatibility with the placeholder roles ------------------------------------------------------------------------------------------

    @Test
    void placeholderRoleChecksGiveIdenticalAnswersThroughTheCatalogue() {
        List<Set<String>> constants = new ArrayList<>(List.of(
                com.opeshealth.governance.application.FormService.READ_ROLES, com.opeshealth.governance.application.FormService.DEFINE_ROLES,
                com.opeshealth.governance.application.FormService.SUBMIT_ROLES, com.opeshealth.governance.application.GovernanceService.READ_ROLES,
                com.opeshealth.governance.application.GovernanceService.CR_READ_ROLES, com.opeshealth.governance.application.GovernanceService.WRITE_ROLES,
                com.opeshealth.governance.application.AuditService.READ_ROLES, com.opeshealth.governance.application.AuditService.PLATFORM_READ_ROLES,
                com.opeshealth.revenue_cycle.application.BillingService.READ_ROLES, com.opeshealth.revenue_cycle.application.BillingService.WRITE_ROLES,
                com.opeshealth.revenue_cycle.application.CashService.READ_ROLES, com.opeshealth.revenue_cycle.application.CashService.WRITE_ROLES,
                com.opeshealth.specialties.application.ProgramsService.ENROL_ROLES, com.opeshealth.specialties.application.ProgramsService.PREGNANCY_READ_ROLES,
                com.opeshealth.specialties.application.ProgramsService.HIV_READ_ROLES, Set.of("admin", "clinician"), Set.of("admin"), Set.of("clinician")));
        // every role that appears in one of the constants, plus ONE role that appears in none (they all behave alike): exhaustive over the role sets that
        // can change an answer without 2^|JWT_ROLES| catalogue lookups (feat/rbac-tightening: the login-role list grew to 15)
        List<String> all = new ArrayList<>(RoleCatalogueDefaults.JWT_ROLES.stream().filter(r -> constants.stream().anyMatch(c -> c.contains(r))).sorted().toList());
        RoleCatalogueDefaults.JWT_ROLES.stream().filter(r -> !all.contains(r)).sorted().findFirst().ifPresent(all::add);
        int checked = 0;
        for (int mask = 0; mask < (1 << all.size()); mask++) { // every possible token role set
            Set<String> roles = new LinkedHashSet<>();
            for (int i = 0; i < all.size(); i++) if ((mask & (1 << i)) != 0) roles.add(all.get(i));
            if (roles.isEmpty()) continue;
            TenantContext c = ctx("ten_r2", "compat" + mask, roles.toArray(new String[0]));
            for (Set<String> allowed : constants) {
                boolean today = c.roles().stream().anyMatch(allowed::contains);
                assertThat(LegacyRoleAdapter.permitted(service, c, allowed)).as("%s vs %s", roles, allowed).isEqualTo(today);
                checked++;
            }
        }
        assertThat(checked).isGreaterThan(200);
        TenantContext noRoles = ctx("ten_r2", "none", "patient");
        assertThatThrownBy(() -> LegacyRoleAdapter.requireRole(service, noRoles, Set.of("admin"))).hasMessage("role not permitted");
        assertThat(LegacyRoleAdapter.permitted(service, noRoles, Set.of())).isFalse(); // default deny
    }

    @Test
    void jwtRolesMapToTheCatalogue() {
        var admin = service.effectivePermissions(ctx("ten_r2", "a", "admin"));
        assertThat(admin).contains("CLINICAL_PHI_EXPORT", "manage_hr", "modify_tariffs", "FHIR_INGEST", "legacy.role.admin").doesNotContain("manage_tenants", "dispense_pharmacy", "ROTATE_STUDY_SALT");
        var sup = service.effectivePermissions(ctx("ten_r2", "s", "saas_admin"));
        assertThat(sup).contains("manage_tenants", "dispense_pharmacy", "ROTATE_STUDY_SALT", "CLINICAL_PHI_EXPORT");
        var clin = service.effectivePermissions(ctx("ten_r2", "c", "clinician"));
        assertThat(clin).containsExactlyInAnyOrder("clinical_consult", "RESEARCH_DEID_EXPORT", "legacy.role.clinician");
        assertThat(service.effectivePermissions(ctx("ten_r2", "p", "patient"))).containsExactly("legacy.role.patient");
        assertThat(service.effectivePermissions(ctx("ten_r2", "r", "research_officer"))).containsExactly("legacy.role.research_officer");
    }

    // ---- HTTP --------------------------------------------------------------------------------------------------------------------------

    @Test
    void httpIsAdminOnlyAndMapsProblems() throws Exception {
        TenantContextHolder.set(ctx("ten_r4", "h-clin", "clinician"));
        mvc.perform(get("/api/v1/platform/roles")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_r4", "h-adm", "admin"));
        mvc.perform(get("/api/v1/platform/roles")).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(6));
        mvc.perform(put("/api/v1/platform/roles/senior_doctor/permissions/forensic_audit").contentType(MediaType.APPLICATION_JSON).content("{\"allowed\":true,\"reason\":\"r\"}"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/v1/platform/roles/senior_doctor/permissions/forensic_audit").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/platform/roles/assignments/grant").contentType(MediaType.APPLICATION_JSON).content("{\"subjectId\":\"u9\",\"roleKey\":\"super_admin\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/platform/roles/assignments/grant").contentType(MediaType.APPLICATION_JSON).content("{\"subjectId\":\"u9\",\"roleKey\":\"nope\"}")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/platform/roles/assignments/grant").contentType(MediaType.APPLICATION_JSON).content("{\"subjectId\":\"u9\",\"roleKey\":\"cashier\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.roles[0]").value("cashier"));
        mvc.perform(get("/api/v1/platform/roles/assignments").param("subjectId", "u9")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/platform/roles/assignment-history")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/platform/roles/permission-history")).andExpect(status().isOk());
    }

    // ---- If-Match (optimistic concurrency on one role's permission state) --------------------------------------------------------------

    private static String etagOf(TenantContext c, String roleKey) { return service.listRoles(c).stream().filter(v -> v.roleKey().equals(roleKey)).findFirst().orElseThrow().etag(); }

    @Test
    void ifMatchIsCheckedAgainstTheCurrentRoleStateAndTheRoleIsRefusedBeforeTheBody() throws Exception {
        TenantContext admin = ctx("ten_r5", "e-adm", "admin");
        String first = etagOf(admin, "senior_doctor");
        String url = "/api/v1/platform/roles/senior_doctor/permissions/manage_hr";
        TenantContextHolder.set(ctx("ten_r5", "e-clin", "clinician"));   // refused role: 403 with no body, a bad body or a stale validator (never 400/412 first)
        mvc.perform(put(url)).andExpect(status().isForbidden());
        mvc.perform(put(url).header("If-Match", "\"stale\"").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        TenantContextHolder.set(admin);
        mvc.perform(put(url).header("If-Match", "\"stale\"").contentType(MediaType.APPLICATION_JSON).content("{\"allowed\":true}")).andExpect(status().isPreconditionFailed());
        assertThat(etagOf(admin, "senior_doctor")).as("a refused write changes nothing").isEqualTo(first);
        String second = mvc.perform(put(url).header("If-Match", first).contentType(MediaType.APPLICATION_JSON).content("{\"allowed\":true}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.etag").exists()).andReturn().getResponse().getHeader("ETag");
        assertThat(second).isNotEqualTo(first).isEqualTo(etagOf(admin, "senior_doctor"));
        mvc.perform(put(url).header("If-Match", first).contentType(MediaType.APPLICATION_JSON).content("{\"allowed\":false}")).andExpect(status().isPreconditionFailed());
        // the validator is per tenant state: another tenant's untouched role still has the seed validator, and its own writes do not move this one
        assertThat(etagOf(ctx("ten_r6", "e-adm6", "admin"), "senior_doctor")).isEqualTo(first);
        assertThat(owner.queryForObject("select count(*) from platform.role_permission_events where tenant_id = 'ten_r5'", Integer.class)).as("only the accepted change is in the history").isEqualTo(1);
    }

    @Test
    void ifMatchSeesAConcurrentCommittedChangeOfTheSameRole() throws Exception {
        TenantContext admin = ctx("ten_r6", "c-adm", "admin");
        String stale = etagOf(admin, "triage_nurse");
        String before = "select allowed from platform.role_permissions where tenant_id = 'ten_r6' and role_key = 'triage_nurse' and permission_code = 'clinical_consult'";
        boolean was = owner.queryForObject(before, Boolean.class);
        var pool = java.util.concurrent.Executors.newSingleThreadExecutor();
        try (Connection other = pg.getPostgresDatabase().getConnection(); Statement s = other.createStatement()) {
            other.setAutoCommit(false);   // a concurrent writer that has changed another permission of the same role and not committed yet
            s.executeUpdate("update platform.role_permissions set allowed = not allowed where tenant_id = 'ten_r6' and role_key = 'triage_nurse' and permission_code = 'manage_hr'");
            var racing = pool.submit(() -> service.setPermission(admin, "triage_nurse", "clinical_consult", !was, "racing", stale));
            long deadline = System.currentTimeMillis() + 20_000;
            while (owner.queryForObject("select count(*) from pg_stat_activity where wait_event_type = 'Lock' and usename = 'rc_login'", Integer.class) == 0) {
                assertThat(racing.isDone()).as("the second writer must wait for the first, not decide on a stale snapshot").isFalse();
                assertThat(System.currentTimeMillis()).isLessThan(deadline);
                Thread.sleep(50);
            }
            other.commit();
            assertThatThrownBy(() -> racing.get(20, java.util.concurrent.TimeUnit.SECONDS)).hasCauseInstanceOf(RoleException.class)
                    .satisfies(e -> assertThat(((RoleException) e.getCause()).kind()).isEqualTo(RoleException.Kind.PRECONDITION_FAILED));
        } finally {
            pool.shutdownNow();
        }
        assertThat(owner.queryForObject(before, Boolean.class)).as("the stale write was not applied").isEqualTo(was);
    }
}
