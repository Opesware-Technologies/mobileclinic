package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.api.UserMembershipProblemAdvice;
import com.opeshealth.platform.api.UserMembershipsController;
import com.opeshealth.platform.application.ClaimsPublisher;
import com.opeshealth.platform.application.RoleCatalogueService;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.UserMembershipException;
import com.opeshealth.platform.application.UserMembershipRepository.Membership;
import com.opeshealth.platform.application.UserMembershipService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcRoleRepository;
import com.opeshealth.platform.infrastructure.persistence.JdbcUserMembershipRepository;
import com.opeshealth.platform.infrastructure.persistence.LoggingClaimsPublisher;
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

/** D232: the authoritative user to tenant/facility membership on real PostgreSQL as the NOBYPASSRLS app role. */
class UserMembershipTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static UserMembershipService service;
    private static RoleCatalogueService roleService;
    private static MockMvc mvc;
    private static final List<ClaimsPublisher.ClaimSet> PUBLISHED = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(UserMembershipTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE um_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_m' || g, 'M' || g FROM generate_series(1, 3) g");
            // fixture only (F2, D247): facility ids must now exist in the tenant; FORCE RLS binds the owner too, hence one bound transaction per tenant
            for (int t = 1; t <= 3; t++) {
                s.execute("BEGIN");
                s.execute("SELECT set_config('app.tenant_id', 'ten_m" + t + "', true)");
                s.execute("INSERT INTO platform.facilities (tenant_id, facility_id, display_name) SELECT 'ten_m" + t + "', f, f FROM unnest(ARRAY['f1', 'f2', 'f9']) f");
                s.execute("COMMIT");
            }
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("um_login", "postgres"), "um_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        TX = tx;
        var roles = new JdbcRoleRepository(app);
        roleService = new RoleCatalogueService(tx, roles, Clock.systemUTC());
        service = new UserMembershipService(tx, new JdbcUserMembershipRepository(app), roles, new LoggingClaimsPublisher() {
            @Override
            public Result publish(ClaimSet claims) { PUBLISHED.add(claims); return super.publish(claims); }
        }, Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new UserMembershipsController(service)).setControllerAdvice(new UserMembershipProblemAdvice()).build();
    }

    private static RlsTenantScopedTransactions TX;

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @Test
    void aMembershipCreatedWithAnEmailGetsTheWelcomeEmailAfterTheCommitAndAMailFailureNeverBreaksIt() {
        List<com.opeshealth.platform.application.mail.WelcomeMailer.Welcome> sent = new java.util.concurrent.CopyOnWriteArrayList<>();
        UserMembershipService s = new UserMembershipService(TX, new JdbcUserMembershipRepository(app), new JdbcRoleRepository(app), new LoggingClaimsPublisher(), Clock.systemUTC())
                .withWelcomeMailer(sent::add);
        var a = admin("ten_m3", "adm-3", "*");
        s.create(a, "uid-w1", "Synthetic Midwife", List.of("f2"), "onboarding", "midwife@clinic.example");
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).kind()).isEqualTo("welcome_staff");
        assertThat(sent.get(0).email()).isEqualTo("midwife@clinic.example");
        assertThat(sent.get(0).fullName()).isEqualTo("Synthetic Midwife");
        assertThat(sent.get(0).facilityName()).isEqualTo("f2");   // the facility's display name (fixture: = its id)
        s.create(a, "uid-w2", "No Mail", List.of("f1"), null);   // no address: no e-mail
        s.create(a, "uid-w3", "No Mail", List.of("f1"), null, "  ");
        assertThat(sent).hasSize(1);
        // an invalid address is refused before anything is written
        assertThatThrownBy(() -> s.create(a, "uid-w4", "X", List.of("f1"), null, "not-an-address"))
                .isInstanceOfSatisfying(UserMembershipException.class, e -> assertThat(e.kind()).isEqualTo(UserMembershipException.Kind.INVALID));
        assertThat(owner.queryForObject("select count(*) from platform.user_memberships where subject_id = 'uid-w4'", Integer.class)).isZero();
        // a conflict sends nothing
        assertThatThrownBy(() -> s.create(a, "uid-w1", "Again", List.of("f1"), null, "midwife@clinic.example")).isInstanceOf(UserMembershipException.class);
        assertThat(sent).hasSize(1);
        // a mailer that throws never fails the account creation
        UserMembershipService broken = new UserMembershipService(TX, new JdbcUserMembershipRepository(app), new JdbcRoleRepository(app), new LoggingClaimsPublisher(), Clock.systemUTC())
                .withWelcomeMailer(w -> { throw new IllegalStateException("smtp down"); });
        assertThat(broken.create(a, "uid-w5", "Resilient", List.of("f1"), null, "resilient@clinic.example").status()).isEqualTo("active");
        assertThat(owner.queryForObject("select count(*) from platform.user_memberships where subject_id = 'uid-w5'", Integer.class)).isEqualTo(1);
    }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext admin(String tenant, String actor, String... facilities) { return new TenantContext(tenant, Set.of(facilities), actor, Set.of("admin"), true); }

    private static TenantContext clinician(String tenant) { return new TenantContext(tenant, Set.of("*"), "c1", Set.of("clinician"), false); }

    @Test
    void createsAndReadsAMembershipWithFacilityScope() {
        var a = admin("ten_m1", "adm-1", "*");
        Membership m = service.create(a, "uid-001", "Synthetic Nurse", List.of("f1", "f2"), "onboarding");
        assertThat(m.status()).isEqualTo("active");
        assertThat(m.facilityIds()).containsExactly("f1", "f2");
        assertThat(service.get(a, "uid-001").version()).isEqualTo(1);
        assertThat(service.list(a, 50)).extracting(Membership::subjectId).contains("uid-001");
        assertThat(service.history(a, "uid-001", 10)).extracting("action").containsExactly("create");
    }

    @Test
    void anIdentityBelongsToOneTenantOnlyAndTenantsCannotSeeEachOther() {
        service.create(admin("ten_m1", "adm-1", "*"), "uid-shared", "X", List.of("f1"), null);
        assertThatThrownBy(() -> service.create(admin("ten_m2", "adm-2", "*"), "uid-shared", "X", List.of("f1"), null))
                .isInstanceOfSatisfying(UserMembershipException.class, e -> assertThat(e.kind()).isEqualTo(UserMembershipException.Kind.CONFLICT));
        var b = admin("ten_m2", "adm-2", "*");
        assertThatThrownBy(() -> service.get(b, "uid-shared")).isInstanceOfSatisfying(UserMembershipException.class, e -> assertThat(e.kind()).isEqualTo(UserMembershipException.Kind.NOT_FOUND));
        assertThat(service.list(b, 50)).extracting(Membership::subjectId).doesNotContain("uid-shared");
        assertThat(owner.queryForObject("select count(*) from platform.user_memberships where subject_id = 'uid-shared'", Integer.class)).isEqualTo(1);
    }

    @Test
    void onlyAnAdminMayManageMemberships() {
        var c = clinician("ten_m1");
        assertThatThrownBy(() -> service.create(c, "uid-x", null, List.of(), null)).isInstanceOf(UserMembershipException.class);
        assertThatThrownBy(() -> service.list(c, 5)).isInstanceOf(UserMembershipException.class);
        assertThatThrownBy(() -> service.claimsFor(c, "uid-001")).isInstanceOf(UserMembershipException.class);
        assertThatThrownBy(() -> service.publishClaims(c, "uid-001", null)).isInstanceOf(UserMembershipException.class);
    }

    @Test
    void anAdminCannotAssignOrStripAFacilityItCannotAccess() {
        service.create(admin("ten_m1", "adm-1", "*"), "uid-wide", null, List.of("f1", "f9"), null);
        var narrow = admin("ten_m1", "adm-f1", "f1");
        assertThatThrownBy(() -> service.create(narrow, "uid-n1", null, List.of("f1", "f2"), null)).isInstanceOf(UserMembershipException.class);
        assertThatThrownBy(() -> service.setFacilities(narrow, "uid-wide", 1, List.of("f1"), null)).isInstanceOf(UserMembershipException.class);
        assertThatThrownBy(() -> service.suspend(narrow, "uid-wide", 1, null)).isInstanceOf(UserMembershipException.class);
        assertThat(service.create(narrow, "uid-n2", null, List.of("f1"), null).facilityIds()).containsExactly("f1");
    }

    @Test
    void suspendReactivateAndVersionChecks() {
        var a = admin("ten_m1", "adm-1", "*");
        service.create(a, "uid-s", null, List.of("f1"), null);
        Membership s = service.suspend(a, "uid-s", 1, "left the clinic");
        assertThat(s.status()).isEqualTo("suspended");
        assertThat(s.version()).isEqualTo(2);
        assertThatThrownBy(() -> service.reactivate(a, "uid-s", 1, null)).isInstanceOfSatisfying(UserMembershipException.class, e -> assertThat(e.kind()).isEqualTo(UserMembershipException.Kind.CONFLICT));
        assertThat(service.reactivate(a, "uid-s", 2, null).status()).isEqualTo("active");
        assertThat(service.history(a, "uid-s", 10)).extracting("action").containsExactly("reactivate", "suspend", "create");
        service.create(a, "adm-1", "self", List.of(), null);
        assertThatThrownBy(() -> service.suspend(a, "adm-1", 1, null)).isInstanceOfSatisfying(UserMembershipException.class, e -> assertThat(e.kind()).isEqualTo(UserMembershipException.Kind.FORBIDDEN));
    }

    @Test
    void theClaimSetIsDerivedFromMembershipAndRoleAssignmentsOnly() {
        var a = admin("ten_m3", "adm-3", "*");
        roleService.listRoles(a);   // seeds the tenant's role catalogue
        service.create(a, "uid-claims", null, List.of("f1"), null);
        for (String role : new String[] {"senior_doctor", "pharmacist"})   // two catalogue roles with a login role (pharmacist since D760)
            owner.update("insert into platform.role_assignment_events (event_id, tenant_id, subject_id, role_key, action, actor_id, occurred_at) values (gen_random_uuid(), 'ten_m3', 'uid-claims', ?, 'grant', 'adm-3', now())", role);
        var claims = service.claimsFor(a, "uid-claims");
        assertThat(claims.tenantId()).isEqualTo("ten_m3");
        assertThat(claims.enabled()).isTrue();
        assertThat(claims.allowedFacilityIds()).containsExactly("f1");
        assertThat(claims.roles()).containsExactlyInAnyOrder("clinician", "pharmacist");   // login roles of senior_doctor and pharmacist (D760: pharmacist is now a desk login role)
        service.suspend(a, "uid-claims", 1, null);
        var off = service.claimsFor(a, "uid-claims");
        assertThat(off.enabled()).isFalse();
        assertThat(off.allowedFacilityIds()).isEmpty();
        assertThat(off.roles()).isEmpty();
    }

    @Test
    void publishingWithTheDefaultPortPublishesNothingAndSaysSo() {
        var a = admin("ten_m1", "adm-1", "*");
        service.create(a, "uid-pub", null, List.of("f1"), null);
        PUBLISHED.clear();
        var r = service.publishClaims(a, "uid-pub", "test");
        assertThat(r.published()).isFalse();
        assertThat(r.detail()).contains("no claims publisher");
        assertThat(PUBLISHED).hasSize(1);
        assertThat(service.history(a, "uid-pub", 5)).extracting("action").contains("claims_publish");
    }

    @Test
    void historyIsAppendOnlyAndMembershipsCannotBeDeletedOrReassigned() {
        var a = admin("ten_m1", "adm-1", "*");
        service.create(a, "uid-imm", null, List.of(), null);
        assertThatThrownBy(() -> owner.update("update platform.user_membership_events set detail = 'x' where subject_id = 'uid-imm'")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> owner.update("delete from platform.user_membership_events where subject_id = 'uid-imm'")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> app.update("delete from platform.user_memberships where subject_id = 'uid-imm'")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> app.update("update platform.user_memberships set tenant_id = 'ten_m2' where subject_id = 'uid-imm'")).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void httpFlowCreateDuplicateAndErrors() throws Exception {
        var a = admin("ten_m2", "adm-2", "*");
        TenantContextHolder.set(a);
        mvc.perform(post("/api/v1/platform/user-memberships").contentType(MediaType.APPLICATION_JSON).content("{\"subjectId\":\"uid-http\",\"facilityIds\":[\"f1\"]}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("active"));
        mvc.perform(post("/api/v1/platform/user-memberships").contentType(MediaType.APPLICATION_JSON).content("{\"subjectId\":\"uid-http\"}")).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/platform/user-memberships").contentType(MediaType.APPLICATION_JSON).content("{\"subjectId\":\" \"}")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/platform/user-memberships/uid-http")).andExpect(status().isOk()).andExpect(jsonPath("$.facilityIds[0]").value("f1"));
        mvc.perform(get("/api/v1/platform/user-memberships/nobody")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/platform/user-memberships/uid-http/suspension").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}")).andExpect(status().isBadRequest());   // version required
        mvc.perform(post("/api/v1/platform/user-memberships/uid-http/claims-publication")).andExpect(status().isOk()).andExpect(jsonPath("$.published").value(false));
        TenantContextHolder.set(clinician("ten_m2"));
        mvc.perform(get("/api/v1/platform/user-memberships")).andExpect(status().isForbidden());
    }
}
