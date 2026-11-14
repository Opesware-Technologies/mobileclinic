package com.opeshealth.platform;

import static com.opeshealth.platform.SyntheticIdentity.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.api.IdentityController;
import com.opeshealth.platform.api.IdentityProblemAdvice;
import com.opeshealth.platform.api.UserMembershipProblemAdvice;
import com.opeshealth.platform.api.UserMembershipsController;
import com.opeshealth.platform.api.TokenExchangeController;
import com.opeshealth.platform.application.RoleCatalogueService;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.identity.BackendTokens;
import com.opeshealth.platform.application.UserMembershipException;
import com.opeshealth.platform.application.UserMembershipException.Kind;
import com.opeshealth.platform.application.UserMembershipService;
import com.opeshealth.platform.application.identity.LoginRoleService;
import com.opeshealth.platform.infrastructure.persistence.JdbcUserMembershipRepository;
import com.opeshealth.platform.infrastructure.persistence.LoggingClaimsPublisher;
import com.opeshealth.platform.application.identity.IdentityBridge;
import com.opeshealth.platform.application.identity.IdentityException;
import com.opeshealth.platform.application.identity.IdentityException.Reason;
import com.opeshealth.platform.application.identity.IdentityPolicy;
import com.opeshealth.platform.application.identity.MembershipClaimMapper;
import com.opeshealth.platform.application.identity.TokenExchangeService;
import com.opeshealth.platform.domain.ApiProducts;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdentityRepository;
import com.opeshealth.platform.infrastructure.persistence.JdbcRoleRepository;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.platform.infrastructure.security.identity.BackendTokenService;
import com.opeshealth.platform.infrastructure.security.identity.BrokeredJwtMapper;
import com.opeshealth.platform.infrastructure.security.identity.CachingJwksSource;
import com.opeshealth.platform.infrastructure.security.identity.FirebaseTokenVerifier;
import com.opeshealth.platform.infrastructure.security.identity.IdentityBridgeAuthenticationFilter;
import com.opeshealth.platform.infrastructure.security.identity.IdentityBridgeFactory;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Membership-enforced identity bridge on real PostgreSQL as the NOBYPASSRLS app role (docs/IDENTITY_THREAT_MODEL.md part 2, M12-M27), on top of
 * the user membership of D232 (platform.user_memberships, managed by UserMembershipService):
 * tenant, facilities and roles come only from the server-side table; disabled users and deprovisioned tenants fail closed; RLS read and
 * write isolation; append-only history; admin escalation guards; HTTP with the real authentication filter. Tokens are signed with a
 * key generated here and verified through a fake JWKS fetcher (no network).
 */
class IdentityMembershipTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RlsTenantScopedTransactions tx;
    private static JdbcIdentityRepository repo;
    private static RoleCatalogueService catalogue;
    private static UserMembershipService memberships;
    private static LoginRoleService loginRoles;
    private static MutableClock clock;
    private static Key google;
    private static FirebaseTokenVerifier verifier;
    private static IdentityBridge bridge;
    private static MockMvc mvc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(IdentityMembershipTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE id_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_i' || g, 'I' || g FROM generate_series(1, 6) g");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_platform', 'Platform')");
            // facilities need a tenant-bound session even for the owner (FORCE RLS)
            for (String[] f : new String[][] {{"ten_i1", "fac_a1"}, {"ten_i1", "fac_a2"}, {"ten_i2", "fac_b1"}}) {
                s.execute("BEGIN");
                s.execute("SELECT set_config('app.tenant_id', '" + f[0] + "', true)");
                s.execute("INSERT INTO platform.facilities (tenant_id, facility_id, display_name) VALUES ('" + f[0] + "', '" + f[1] + "', '" + f[1] + "')");
                s.execute("COMMIT");
            }
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("id_login", "postgres"), "id_login", "x");
        app = new JdbcTemplate(ds);
        DataSourceTransactionManager tm = new DataSourceTransactionManager(ds);
        tx = new RlsTenantScopedTransactions(tm, app);
        repo = new JdbcIdentityRepository(app, tm);
        clock = new MutableClock(T0);
        JdbcRoleRepository roleRepo = new JdbcRoleRepository(app);
        catalogue = new RoleCatalogueService(tx, roleRepo, clock);
        memberships = new UserMembershipService(tx, new JdbcUserMembershipRepository(app), roleRepo, new LoggingClaimsPublisher(), clock);
        loginRoles = new LoginRoleService(tx, repo, catalogue, IdentityPolicy.defaults(), clock);
        google = newKey("kid-google-1");
        verifier = new FirebaseTokenVerifier(PROJECT, new CachingJwksSource(new FakeFetcher(jwks(google)), JWKS_URI, IdentityBridgeFactory.JWKS_HOSTS, clock, Duration.ofHours(1),
                Duration.ofSeconds(60), Duration.ofHours(24)), clock, Duration.ofSeconds(60));
        bridge = IdentityBridgeFactory.firebaseMembership(verifier, repo, IdentityPolicy.defaults());
        mvc = MockMvcBuilders.standaloneSetup(new IdentityController(loginRoles), new UserMembershipsController(memberships))
                .setControllerAdvice(new IdentityProblemAdvice(), new UserMembershipProblemAdvice()).addFilters(new IdentityBridgeAuthenticationFilter(bridge)).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() {
        assertThat(TenantContextHolder.get()).as("the filter always clears the tenant context").isEmpty();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        TenantContextHolder.clear();
    }

    private static TenantContext admin(String tenant) { return new TenantContext(tenant, Set.of("*"), "boot-admin-" + tenant, Set.of("admin"), true); }

    private static String uid() { return "uid-" + UUID.randomUUID().toString().substring(0, 12); }

    /** Creates a membership through the D232 service, then gives it login roles; returns the resulting membership version. */
    private static long member(String tenant, String subject, Set<String> roles, Set<String> facilities) {
        memberships.create(admin(tenant), subject, "Synthetic " + subject, List.copyOf(facilities), "test");
        return roles.isEmpty() ? 1 : loginRoles.set(admin(tenant), subject, roles, 1L, "test").version();
    }

    /** A fresh active clinician of tenant 1 (no control-plane record). */
    private static String member1() {
        String u = uid();
        member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
        return u;
    }

    private static String bearer(String subject) { return "Bearer " + token(google, subject, clock.instant(), null); }

    /** Owner-role SQL inside ONE transaction bound to a tenant (FORCE RLS applies to the owner too; the setting must not outlive the transaction). */
    private static <T> T asOwner(String tenant, java.util.function.Supplier<T> work) {
        return new org.springframework.transaction.support.TransactionTemplate(new DataSourceTransactionManager(pg.getPostgresDatabase())).execute(st -> {
            owner.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant);
            return work.get();
        });
    }

    /** The database error text sits in the root cause (Spring wraps it). */
    private static void raises(Runnable r, String fragment) {
        assertThatThrownBy(r::run).rootCause().hasMessageContaining(fragment);
    }

    private static void refused(Runnable r, Reason reason) {
        assertThatThrownBy(r::run).isInstanceOfSatisfying(IdentityException.class, e -> assertThat(e.reason()).isEqualTo(reason));
    }

    private static void denied(Runnable r, Kind kind) {
        assertThatThrownBy(r::run).isInstanceOfSatisfying(UserMembershipException.class, e -> assertThat(e.kind()).isEqualTo(kind));
    }

    // ---- mapping: tenant, facilities, roles from the table only ---------------------------------------------------------------------------

    @Test
    void activeMembershipBecomesTheTenantContext() {
        String u = uid();
        member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
        TenantContext ctx = bridge.authenticate(token(google, u, clock.instant(), null));
        assertThat(ctx.tenantId()).isEqualTo("ten_i1");
        assertThat(ctx.actorId()).isEqualTo(u);
        assertThat(ctx.roles()).containsExactly("clinician");
        assertThat(ctx.allowedFacilityIds()).containsExactly("fac_a1");
        assertThat(ctx.canAccessFacility("fac_a2")).isFalse();
        assertThat(ctx.mfaVerified()).isFalse();
        TenantContext mfa = bridge.authenticate(token(google, u, clock.instant(), b -> b.claim("firebase", Map.of("sign_in_second_factor", "phone"))));
        assertThat(mfa.mfaVerified()).isTrue();
        // a membership without login roles authenticates but holds no role (default deny everywhere downstream)
        String bare = uid();
        member("ten_i1", bare, Set.of(), Set.of("*"));
        assertThat(bridge.authenticate(token(google, bare, clock.instant(), null)).roles()).isEmpty();
    }

    @Test
    void verifiedTokenWithoutMembershipIsForbidden() {
        // any Google account can obtain a valid Firebase token; without a membership row it gets nothing (no default tenant, no auto-provisioning)
        String stranger = uid();
        refused(() -> bridge.authenticate(token(google, stranger, clock.instant(), null)), Reason.NO_MEMBERSHIP);
        assertThat(repo.resolve(stranger)).isEmpty();
        assertThat(asOwner("ten_i1", () -> owner.queryForObject("select count(*) from platform.user_memberships where subject_id = ?", Integer.class, stranger))).as("nothing was provisioned").isZero();
    }

    @Test
    void rolesAndScopeInTheFirebaseTokenAreIgnored() {
        String u = uid();
        member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
        // unlike claim mode (D231), custom claims are NOT an authority here: a token carrying wider claims gains nothing
        TenantContext ctx = bridge.authenticate(token(google, u, clock.instant(), b -> b.claim("role", "admin").claim("roles", List.of("admin", "saas_admin"))
                .claim("realm_access", Map.of("roles", List.of("admin", "saas_admin", "platform_admin"))).claim("allowed_facility_ids", List.of("*", "fac_a2", "fac_b1")).claim("admin", true)));
        assertThat(ctx.roles()).containsExactly("clinician");
        assertThat(ctx.allowedFacilityIds()).containsExactly("fac_a1");
    }

    @Test
    void conflictingTenantClaimIsRejected() {
        String u = uid();
        member("ten_i1", u, Set.of("clinician"), Set.of());
        // tenant switching through a (signed) custom claim, e.g. stale claims after a move: not an override, a refusal
        refused(() -> bridge.authenticate(token(google, u, clock.instant(), b -> b.claim("tenant_id", "ten_i2"))), Reason.TENANT_CLAIM_CONFLICT);
        refused(() -> bridge.authenticate(token(google, u, clock.instant(), b -> b.claim("tenant_id", List.of("ten_i1", "ten_i2")))), Reason.TENANT_CLAIM_CONFLICT);
        assertThat(bridge.authenticate(token(google, u, clock.instant(), b -> b.claim("tenant_id", "ten_i1"))).tenantId()).isEqualTo("ten_i1");
    }

    @Test
    void suspendedUsersFailClosedOnTheNextRequest() {
        String u = uid();
        long v = member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
        String sameToken = token(google, u, clock.instant(), null); // still valid for almost an hour
        assertThat(bridge.authenticate(sameToken).tenantId()).isEqualTo("ten_i1");
        memberships.suspend(admin("ten_i1"), u, v, "device lost");
        refused(() -> bridge.authenticate(sameToken), Reason.USER_INACTIVE);
        memberships.reactivate(admin("ten_i1"), u, v + 1, "device found");
        assertThat(bridge.authenticate(sameToken).tenantId()).isEqualTo("ten_i1");
    }

    @Test
    void deprovisionedTenantFailsClosed() {
        String u = uid();
        member("ten_i3", u, Set.of("admin"), Set.of("*"));
        assertThat(bridge.authenticate(token(google, u, clock.instant(), null)).tenantId()).as("no control-plane record: owner-SQL tenant").isEqualTo("ten_i3");
        owner.update("insert into platform.cp_subscriptions (tenant_id, plan_id, status, monthly_fee_xaf, billing_cycle, updated_at, updated_by) "
                + "select 'ten_i3', (select plan_id from platform.cp_plans limit 1), 'active', 0, 'monthly', now(), 'test'");
        assertThat(bridge.authenticate(token(google, u, clock.instant(), null)).tenantId()).isEqualTo("ten_i3");
        // suspended: allowed by default (owner decision), blocked when the owner configures it
        owner.update("update platform.cp_subscriptions set status = 'suspended' where tenant_id = 'ten_i3'");
        TenantContext inSuspendedClinic = bridge.authenticate(token(google, u, clock.instant(), null));
        assertThat(inSuspendedClinic.tenantId()).isEqualTo("ten_i3");
        // owner decision: staff of a suspended clinic keep working and are WARNED; nothing is deleted
        var me = loginRoles.me(inSuspendedClinic);
        assertThat(me.tenantStatus()).isEqualTo("suspended");
        assertThat(me.warnings()).containsExactly("tenant_suspended");
        assertThat(loginRoles.me(bridge.authenticate(token(google, member1(), clock.instant(), null))).warnings()).as("a clinic in good standing: no warning").isEmpty();
        IdentityBridge strict = IdentityBridgeFactory.firebaseMembership(verifier, repo, new IdentityPolicy(Set.of("deprovisioned", "suspended"), null, null));
        refused(() -> strict.authenticate(token(google, u, clock.instant(), null)), Reason.TENANT_BLOCKED);
        owner.update("update platform.cp_subscriptions set status = 'deprovisioned' where tenant_id = 'ten_i3'");
        refused(() -> bridge.authenticate(token(google, u, clock.instant(), null)), Reason.TENANT_BLOCKED);
        // the status function answers only for the tenant bound to the transaction
        assertThat(tx.execute(admin("ten_i1"), () -> app.queryForObject("select platform.identity_tenant_status()", String.class))).isNull();
        assertThat(app.queryForObject("select platform.identity_tenant_status()", String.class)).as("no tenant bound").isNull();
    }

    @Test
    void facilityOfAnotherTenantCannotBeGrantedAndNeverReachesTheContext() {
        // write time (F2): fac_b1 exists, but in tenant 2: for tenant 1 it is simply unknown
        for (List<String> bad : List.of(List.of("fac_b1"), List.of("fac_a1", "fac_ghost"), List.of("*", "fac_b1")))
            denied(() -> memberships.create(admin("ten_i1"), uid(), null, bad, "cross-tenant facility injection attempt"), Kind.INVALID);
        String u = uid();
        long v = member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
        denied(() -> memberships.setFacilities(admin("ten_i1"), u, v, List.of("fac_a1", "fac_b1"), "inject"), Kind.INVALID);
        assertThat(memberships.setFacilities(admin("ten_i1"), u, v, List.of("fac_a1", "fac_a2"), "second site").facilityIds()).containsExactly("fac_a1", "fac_a2");
        // defence in depth at authentication: a row written around the service (owner SQL, a facility removed later) is filtered to the tenant's own facilities
        asOwner("ten_i1", () -> owner.update("update platform.user_memberships set facility_ids = '{fac_a1,fac_b1,fac_ghost}', version = version + 1 where subject_id = ?", u));
        assertThat(bridge.authenticate(token(google, u, clock.instant(), null)).allowedFacilityIds()).containsExactly("fac_a1");
        String all = uid();
        member("ten_i1", all, Set.of("admin"), Set.of("*"));
        asOwner("ten_i1", () -> owner.update("update platform.user_memberships set facility_ids = '{*,fac_b1}', version = version + 1 where subject_id = ?", all));
        assertThat(bridge.authenticate(token(google, all, clock.instant(), null)).allowedFacilityIds()).containsExactly("*");
        String none = uid();
        member("ten_i1", none, Set.of("clinician"), Set.of());
        asOwner("ten_i1", () -> owner.update("update platform.user_memberships set facility_ids = '{fac_b1}', version = version + 1 where subject_id = ?", none));
        TenantContext ctx = bridge.authenticate(token(google, none, clock.instant(), null));
        assertThat(ctx.allowedFacilityIds()).isEmpty();
        assertThat(ctx.canAccessFacility("fac_b1")).isFalse();
    }

    @Test
    void platformAdminOnlyFromThePlatformTenant() {
        String clinic = uid(), platform = uid();
        for (String[] r : new String[][] {{"ten_i1", clinic}, {"ten_platform", platform}})
            asOwner(r[0], () -> owner.update("insert into platform.user_memberships (tenant_id, subject_id, status, login_roles, facility_ids, created_at, created_by, updated_at, updated_by) "
                    + "values (?, ?, 'active', '{admin,platform_admin}', '{*}', now(), 'owner-sql', now(), 'owner-sql')", r[0], r[1]));
        assertThat(bridge.authenticate(token(google, platform, clock.instant(), null)).roles()).as("unset platform tenant: nobody").containsExactly("admin");
        IdentityBridge configured = IdentityBridgeFactory.firebaseMembership(verifier, repo, new IdentityPolicy(null, "ten_platform", null));
        assertThat(configured.authenticate(token(google, platform, clock.instant(), null)).roles()).containsExactlyInAnyOrder("admin", "platform_admin");
        assertThat(configured.authenticate(token(google, clinic, clock.instant(), null)).roles()).as("a clinic membership never yields platform_admin").containsExactly("admin");
    }

    @Test
    void brokeredKeycloakTokenUsesTheMembershipWhenConfigured() {
        // option C hardened: Keycloak verified the token, the table still decides; the token's tenant_id must agree
        String sub = uid(), iss = "https://keycloak.example/realms/opes";
        member("ten_i1", sub, Set.of("clinician"), Set.of("fac_a2"));
        BrokeredJwtMapper mapper = new BrokeredJwtMapper(new MembershipClaimMapper(repo, IdentityPolicy.defaults()));
        Jwt ok = Jwt.withTokenValue("t").header("alg", "RS256").issuer(iss).subject(sub).claim("tenant_id", "ten_i1").claim("realm_access", Map.of("roles", List.of("admin")))
                .claim("allowed_facility_ids", List.of("*")).build();
        TenantContext ctx = mapper.toContext(ok);
        assertThat(ctx.roles()).as("realm roles are not the authority in membership mode").containsExactly("clinician");
        assertThat(ctx.allowedFacilityIds()).containsExactly("fac_a2");
        Jwt switching = Jwt.withTokenValue("t").header("alg", "RS256").issuer(iss).subject(sub).claim("tenant_id", "ten_i2").build();
        refused(() -> mapper.toContext(switching), Reason.TENANT_CLAIM_CONFLICT);
        Jwt stranger = Jwt.withTokenValue("t").header("alg", "RS256").issuer(iss).subject(uid()).claim("tenant_id", "ten_i1").claim("realm_access", Map.of("roles", List.of("admin"))).build();
        refused(() -> mapper.toContext(stranger), Reason.NO_MEMBERSHIP);
    }

    // ---- one identity, one tenant; RLS ----------------------------------------------------------------------------------------------------

    @Test
    void subjectCannotBelongToTwoTenants() {
        String u = uid();
        member("ten_i1", u, Set.of("clinician"), Set.of());
        denied(() -> member("ten_i2", u, Set.of("admin"), Set.of("*")), Kind.CONFLICT);
        // even owner SQL cannot register a subject twice (D232 unique index spanning tenants)
        raises(() -> asOwner("ten_i2", () -> owner.update("insert into platform.user_memberships (tenant_id, subject_id, status, created_at, created_by, updated_at, updated_by) "
                + "values ('ten_i2', ?, 'active', now(), 'o', now(), 'o')", u)), "user_membership_subject_unique");
        assertThat(bridge.authenticate(token(google, u, clock.instant(), null)).tenantId()).isEqualTo("ten_i1");
    }

    @Test
    void rlsIsolatesLoginRolesReadAndWrite() {
        String a = uid(), b = uid();
        member("ten_i1", a, Set.of("clinician"), Set.of("fac_a1"));
        long vb = member("ten_i2", b, Set.of("clinician"), Set.of("fac_b1"));
        denied(() -> loginRoles.get(admin("ten_i1"), b), Kind.NOT_FOUND);
        denied(() -> loginRoles.set(admin("ten_i1"), b, Set.of("admin"), vb, "cross-tenant attempt"), Kind.NOT_FOUND);
        tx.execute(admin("ten_i1"), () -> {
            assertThat(app.queryForObject("select count(*) from platform.user_memberships where tenant_id = 'ten_i2'", Integer.class)).isZero();
            assertThat(app.update("update platform.user_memberships set login_roles = '{admin}', version = version + 1 where subject_id = ?", b)).isZero();
            return null;
        });
        assertThat(loginRoles.get(admin("ten_i2"), b).roles()).containsExactly("clinician");
        // no tenant bound: nothing at all
        assertThat(app.queryForObject("select count(*) from platform.user_memberships", Integer.class)).isZero();
    }

    @Test
    void lookupPolicyExposesOnlyTheVerifiedSubject() {
        String a = uid(), b = uid();
        member("ten_i1", a, Set.of("clinician"), Set.of());
        member("ten_i2", b, Set.of("clinician"), Set.of());
        new org.springframework.transaction.support.TransactionTemplate(new DataSourceTransactionManager(app.getDataSource())).executeWithoutResult(s -> {
            assertThat(app.queryForObject("select count(*) from platform.user_memberships", Integer.class)).as("no setting: nothing").isZero();
            app.queryForObject("select set_config('app.identity_subject', ?, true)", String.class, a);
            assertThat(app.queryForList("select subject_id from platform.user_memberships", String.class)).containsExactly(a);
            assertThat(app.queryForObject("select count(*) from platform.user_membership_events", Integer.class)).as("history is not part of the lookup").isZero();
            // the lookup policy is SELECT-only: it never authorises a write
            assertThat(app.update("update platform.user_memberships set status = 'suspended', version = version + 1 where subject_id = ?", a)).isZero();
        });
        assertThat(app.queryForObject("select count(*) from platform.user_memberships", Integer.class)).as("the setting was transaction-local").isZero();
        assertThat(repo.resolve(a)).isPresent();
        assertThat(repo.resolve(a + "x")).isEmpty();
        assertThat(repo.resolve("")).isEmpty();
        assertThat(repo.resolve(null)).isEmpty();
        // a tenant-bound read of the D232 service is not widened by the policy
        assertThatThrownBy(() -> memberships.get(admin("ten_i1"), b)).isInstanceOf(UserMembershipException.class);
    }

    // ---- login-role guards ----------------------------------------------------------------------------------------------------------------

    @Test
    void nonAdminIsForbidden() {
        String u = uid();
        long v = member("ten_i1", u, Set.of("clinician"), Set.of());
        for (Set<String> roles : List.of(Set.<String>of(), Set.of("clinician"), Set.of("saas_admin"), Set.of("patient", "research_officer"), Set.of("platform_admin"))) {
            TenantContext ctx = new TenantContext("ten_i1", Set.of("*"), "someone", roles, true);
            denied(() -> loginRoles.get(ctx, u), Kind.FORBIDDEN);
            denied(() -> loginRoles.set(ctx, u, Set.of("admin"), v, "x"), Kind.FORBIDDEN);
        }
    }

    @Test
    void adminCannotGrantPlatformRoles() {
        String u = uid();
        long v = member("ten_i1", u, Set.of("clinician"), Set.of());
        for (String r : List.of("saas_admin", "platform_admin", "fhir_partner", "research_officer", "patient"))
            denied(() -> loginRoles.set(admin("ten_i1"), u, Set.of("clinician", r), v, "escalate"), Kind.FORBIDDEN);
        denied(() -> loginRoles.set(admin("ten_i1"), u, Set.of("root"), v, "x"), Kind.INVALID);
        assertThat(loginRoles.get(admin("ten_i1"), u).roles()).containsExactly("clinician");
        // a role set by the owner can neither be added to another user nor stripped by a tenant admin, but the grantable part can change
        String s = uid();
        asOwner("ten_i1", () -> owner.update("insert into platform.user_memberships (tenant_id, subject_id, status, login_roles, created_at, created_by, updated_at, updated_by) "
                + "values ('ten_i1', ?, 'active', '{saas_admin,clinician}', now(), 'owner-sql', now(), 'owner-sql')", s));
        denied(() -> loginRoles.set(admin("ten_i1"), s, Set.of("clinician"), 1L, "strip"), Kind.FORBIDDEN);
        assertThat(loginRoles.set(admin("ten_i1"), s, Set.of("saas_admin", "admin"), 1L, "re-role").roles()).containsExactly("admin", "saas_admin");
        // the database refuses a role outside the closed list even for the owner
        raises(() -> asOwner("ten_i1", () -> owner.update("update platform.user_memberships set login_roles = '{root}', version = version + 1 where subject_id = ?", s)), "check constraint");
    }

    @Test
    void adminCannotChangeItself() {
        String me = uid();
        long v = member("ten_i1", me, Set.of("admin"), Set.of("fac_a1"));
        TenantContext self = new TenantContext("ten_i1", Set.of("*"), me, Set.of("admin"), true);
        denied(() -> loginRoles.set(self, me, Set.of("admin", "clinician"), v, "widen myself"), Kind.FORBIDDEN);
        assertThat(loginRoles.get(admin("ten_i1"), me).version()).isEqualTo(v);
    }

    @Test
    void facilityScopedAdminCannotTouchWiderUsers() {
        TenantContext siteAdmin = new TenantContext("ten_i1", Set.of("fac_a1"), "site-admin", Set.of("admin"), true);
        String mine = uid(), wide = uid(), other = uid();
        long vm = member("ten_i1", mine, Set.of(), Set.of("fac_a1"));
        long vw = member("ten_i1", wide, Set.of("clinician"), Set.of("*"));
        long vo = member("ten_i1", other, Set.of("clinician"), Set.of("fac_a1", "fac_a2"));
        assertThat(loginRoles.set(siteAdmin, mine, Set.of("clinician"), vm, "my site's nurse").roles()).containsExactly("clinician");
        denied(() -> loginRoles.set(siteAdmin, wide, Set.of("admin"), vw, "not mine to touch"), Kind.FORBIDDEN);
        denied(() -> loginRoles.set(siteAdmin, other, Set.of(), vo, "strip"), Kind.FORBIDDEN);
    }

    @Test
    void invalidInputIsRejected() {
        String u = uid();
        long v = member("ten_i1", u, Set.of("clinician"), Set.of());
        denied(() -> loginRoles.set(admin("ten_i1"), u, null, v, "x"), Kind.INVALID);
        denied(() -> loginRoles.set(admin("ten_i1"), u, Set.of("admin"), null, "x"), Kind.INVALID);
        denied(() -> loginRoles.set(admin("ten_i1"), u, Set.of("admin"), v, " "), Kind.INVALID);
        denied(() -> loginRoles.set(admin("ten_i1"), u, Set.of("admin"), v, "x".repeat(501)), Kind.INVALID);
        denied(() -> loginRoles.set(admin("ten_i1"), " ", Set.of("admin"), v, "x"), Kind.INVALID);
        denied(() -> loginRoles.set(admin("ten_i1"), uid(), Set.of("admin"), 1L, "x"), Kind.NOT_FOUND);
        denied(() -> loginRoles.get(admin("ten_i1"), "x' or '1'='1"), Kind.NOT_FOUND);
    }

    @Test
    void staleVersionIsAConflictAndHistoryIsAppendOnly() {
        String u = uid();
        long v = member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1")); // create (v1) + login roles (v2)
        assertThat(v).isEqualTo(2);
        var v3 = loginRoles.set(admin("ten_i1"), u, Set.of("clinician", "admin"), v, "promoted to director");
        assertThat(v3.version()).isEqualTo(3);
        denied(() -> loginRoles.set(admin("ten_i1"), u, Set.of("clinician"), v, "stale"), Kind.CONFLICT);
        // the membership version is ONE lock shared with the D232 changes: a suspend with the old version is stale too
        assertThatThrownBy(() -> memberships.suspend(admin("ten_i1"), u, v, "stale")).isInstanceOf(UserMembershipException.class);
        // repeating the current state is a no-op: no version bump, no event
        assertThat(loginRoles.set(admin("ten_i1"), u, Set.of("admin", "clinician"), 3L, "again").version()).isEqualTo(3);
        var h = memberships.history(admin("ten_i1"), u, 10);
        assertThat(h).extracting(e -> e.action()).containsExactly("set_login_roles", "set_login_roles", "create");
        assertThat(h.get(0).detail()).isEqualTo("admin,clinician");
        assertThat(h.get(0).reason()).isEqualTo("promoted to director");
        assertThat(h.get(0).actorId()).isEqualTo("boot-admin-ten_i1");
        // app role: no UPDATE/DELETE privilege on the history; owner role: the D232 trigger refuses
        raises(() -> tx.execute(admin("ten_i1"), () -> app.update("update platform.user_membership_events set reason = 'rewritten'")), "permission denied");
        raises(() -> tx.execute(admin("ten_i1"), () -> app.update("delete from platform.user_membership_events")), "permission denied");
        raises(() -> asOwner("ten_i1", () -> owner.update("update platform.user_membership_events set reason = 'rewritten' where subject_id = ?", u)), "append-only");
        raises(() -> asOwner("ten_i1", () -> owner.update("insert into platform.user_membership_events (event_id, tenant_id, subject_id, action, actor_id, occurred_at) "
                + "values (gen_random_uuid(), 'ten_i1', ?, 'erase_history', 'x', now())", u)), "check constraint");
    }

    @Test
    void membershipsCannotBeDeletedOrMoved() {
        String u = uid();
        member("ten_i1", u, Set.of("clinician"), Set.of());
        raises(() -> tx.execute(admin("ten_i1"), () -> app.update("delete from platform.user_memberships where subject_id = ?", u)), "permission denied");
        for (String col : List.of("tenant_id = 'ten_i2'", "subject_id = 'someone-else'", "created_by = 'nobody'"))
            raises(() -> tx.execute(admin("ten_i1"), () -> app.update("update platform.user_memberships set " + col + " where subject_id = ?", u)), "permission denied");
        // version must move by exactly one: a write that skips the optimistic lock is refused by the trigger
        raises(() -> tx.execute(admin("ten_i1"), () -> app.update("update platform.user_memberships set login_roles = '{admin}' where subject_id = ?", u)), "version");
        raises(() -> tx.execute(admin("ten_i1"), () -> app.update("update platform.user_memberships set status = 'suspended', version = version + 5 where subject_id = ?", u)), "version");
        raises(() -> asOwner("ten_i1", () -> owner.update("delete from platform.user_memberships where subject_id = ?", u)), "never deleted");
        raises(() -> asOwner("ten_i1", () -> owner.update("update platform.user_memberships set subject_id = 'x', version = version + 1 where subject_id = ?", u)), "immutable");
        assertThat(bridge.authenticate(token(google, u, clock.instant(), null)).roles()).containsExactly("clinician");
    }

    @Test
    void catalogueRolesAreLinkedThroughTheSameSubject() {
        String u = uid();
        member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
        // the caller holds every permission of triage_nurse (none), so the D142 guard lets it grant that role
        catalogue.grantRole(admin("ten_i1"), u, "triage_nurse", "nurse at site A");
        assertThat(catalogue.activeAssignments(admin("ten_i1"), u)).containsExactly("triage_nurse");
        // the bridged context reaches the catalogue: legacy marker from the login role, matrix permission through the role map
        TenantContext ctx = bridge.authenticate(token(google, u, clock.instant(), null));
        assertThat(catalogue.effectivePermissions(ctx)).contains("legacy.role.clinician", "clinical_consult").doesNotContain("legacy.role.admin", "manage_hr");
        var me = loginRoles.me(ctx);
        assertThat(me.tenantId()).isEqualTo("ten_i1");
        assertThat(me.facilityIds()).containsExactly("fac_a1");
        assertThat(me.roles()).containsExactly("clinician");
        assertThat(me.permissions()).contains("clinical_consult");
    }

    // ---- HTTP through the real authentication filter --------------------------------------------------------------------------------------

    @Test
    void http401And403BodiesAreFixed() throws Exception {
        String member = uid();
        member("ten_i1", member, Set.of("clinician"), Set.of());
        String expired = "Bearer " + token(google, member, clock.instant().minusSeconds(7200), null);
        String otherProject = "Bearer " + token(google, member, clock.instant(), b -> b.audience("attacker-project"));
        String unsigned = "Bearer " + b64("{\"alg\":\"none\"}") + "." + b64("{\"sub\":\"" + member + "\"}") + ".";
        String body401 = null;
        for (String h : List.of(expired, otherProject, unsigned, "Bearer garbage", "Bearer ", "bearer x.y.z")) {
            String body = mvc.perform(get("/api/v1/platform/identity/me").header("Authorization", h))
                    .andExpect(status().isUnauthorized()).andExpect(header().string("WWW-Authenticate", "Bearer"))
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json")).andReturn().getResponse().getContentAsString();
            if (body401 == null) body401 = body;
            assertThat(body).as("one body for every reason: %s", h.substring(0, Math.min(20, h.length()))).isEqualTo(body401).doesNotContain(member).doesNotContain("attacker");
        }
        String stranger = uid(), off = uid();
        long v = member("ten_i1", off, Set.of("admin"), Set.of("*"));
        memberships.suspend(admin("ten_i1"), off, v, "x");
        String body403 = null;
        for (String sub : List.of(stranger, off)) {
            String body = mvc.perform(get("/api/v1/platform/identity/me").header("Authorization", bearer(sub))).andExpect(status().isForbidden()).andReturn().getResponse().getContentAsString();
            if (body403 == null) body403 = body;
            assertThat(body).as("unknown and suspended subjects are indistinguishable").isEqualTo(body403).doesNotContain(sub);
        }
    }

    @Test
    void tenantHeaderIsIgnored() throws Exception {
        String a = uid();
        member("ten_i1", a, Set.of("admin"), Set.of("*"));
        String b = uid();
        member("ten_i2", b, Set.of("clinician"), Set.of("fac_b1"));
        // every client-controlled place a tenant or facility could be smuggled in
        mvc.perform(get("/api/v1/platform/identity/me").header("Authorization", bearer(a)).header("X-Tenant-Id", "ten_i2").header("X-Tenant", "ten_i2").header("X-Facility-Id", "fac_b1")
                        .header("X-Opes-Tenant", "ten_i2").header("X-User-Role", "saas_admin").param("tenantId", "ten_i2").param("tenant_id", "ten_i2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tenantId").value("ten_i1")).andExpect(jsonPath("$.roles[0]").value("admin")).andExpect(jsonPath("$.roles.length()").value(1));
        mvc.perform(get("/api/v1/platform/user-memberships").header("Authorization", bearer(a)).header("X-Tenant-Id", "ten_i2").param("tenantId", "ten_i2"))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(b))));
        mvc.perform(get("/api/v1/platform/user-memberships/" + b + "/login-roles").header("Authorization", bearer(a)).header("X-Tenant-Id", "ten_i2")).andExpect(status().isNotFound());
        // a body naming another tenant creates the membership in the CALLER's tenant
        String n = uid();
        mvc.perform(post("/api/v1/platform/user-memberships").header("Authorization", bearer(a)).header("X-Tenant-Id", "ten_i2").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subjectId\":\"" + n + "\",\"tenantId\":\"ten_i2\",\"tenant_id\":\"ten_i2\",\"facilityIds\":[\"fac_a1\"]}"))
                .andExpect(status().isCreated());
        assertThat(owner.queryForObject("select tenant_id from platform.user_memberships where subject_id = ?", String.class, n)).isEqualTo("ten_i1");
    }

    @Test
    void httpLoginRoleRoundTrip() throws Exception {
        String adminSub = uid(), nurse = uid();
        member("ten_i1", adminSub, Set.of("admin"), Set.of("*"));
        mvc.perform(post("/api/v1/platform/user-memberships").header("Authorization", bearer(adminSub)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"subjectId\":\"" + nurse + "\",\"displayName\":\"Synthetic Nurse\",\"facilityIds\":[\"fac_a1\"],\"reason\":\"onboarding\"}")).andExpect(status().isCreated());
        String path = "/api/v1/platform/user-memberships/" + nurse + "/login-roles";
        mvc.perform(get(path).header("Authorization", bearer(adminSub))).andExpect(status().isOk()).andExpect(jsonPath("$.roles.length()").value(0)).andExpect(jsonPath("$.version").value(1));
        // signed in, but no role yet: every admin route refuses
        mvc.perform(get("/api/v1/platform/identity/me").header("Authorization", bearer(nurse))).andExpect(status().isOk()).andExpect(jsonPath("$.roles.length()").value(0))
                .andExpect(jsonPath("$.facilityIds[0]").value("fac_a1"));
        mvc.perform(put(path).header("Authorization", bearer(nurse)).contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"admin\"],\"version\":1,\"reason\":\"self\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(put(path).header("Authorization", bearer(adminSub)).contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"clinician\"],\"version\":1,\"reason\":\"triage nurse\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2)).andExpect(jsonPath("$.roles[0]").value("clinician"));
        mvc.perform(get("/api/v1/platform/identity/me").header("Authorization", bearer(nurse))).andExpect(status().isOk()).andExpect(jsonPath("$.roles[0]").value("clinician"));
        mvc.perform(put(path).header("Authorization", bearer(adminSub)).contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[],\"version\":1,\"reason\":\"stale\"}"))
                .andExpect(status().isConflict());
        mvc.perform(put(path).header("Authorization", bearer(adminSub)).contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"saas_admin\"],\"version\":2,\"reason\":\"escalate\"}"))
                .andExpect(status().isForbidden());
        // suspension through the D232 route takes effect at once for the bridged caller
        mvc.perform(post("/api/v1/platform/user-memberships/" + nurse + "/suspension").header("Authorization", bearer(adminSub)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":2,\"reason\":\"left\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/platform/identity/me").header("Authorization", bearer(nurse))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/platform/user-memberships/" + nurse + "/history").header("Authorization", bearer(adminSub))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3)).andExpect(jsonPath("$.items[1].action").value("set_login_roles")).andExpect(jsonPath("$.items[1].actorId").value(adminSub));
    }

    @Test
    void apiKeysCannotReachIdentityRoutes() {
        for (String p : List.of("/api/v1/platform/identity/me", "/api/v1/platform/user-memberships/x/login-roles", TokenExchangeController.PATH))
            assertThat(ApiProducts.productFor(p)).as(p).isEmpty();
    }

    // ---- owner decision 2026-11-14: queued offline work of a suspended user is accepted, at sync push only ------------------------------

    @org.springframework.web.bind.annotation.RestController
    static class SyncProbe {
        @org.springframework.web.bind.annotation.RequestMapping("/api/v1/sync/**")
        Map<String, Object> any() {
            TenantContext c = TenantContextHolder.require();
            return Map.of("tenant", c.tenantId(), "actor", c.actorId(), "roles", List.copyOf(c.roles()));
        }
    }

    private static MockMvc syncMvc(IdentityPolicy policy) {
        return MockMvcBuilders.standaloneSetup(new SyncProbe(), new IdentityController(loginRoles)).setControllerAdvice(new IdentityProblemAdvice())
                .addFilters(new IdentityBridgeAuthenticationFilter(IdentityBridgeFactory.firebaseMembership(verifier, repo, policy))).build();
    }

    @Test
    void suspendedUserCanDeliverQueuedOfflineWorkAndNothingElse() throws Exception {
        MockMvc sync = syncMvc(IdentityPolicy.defaults());
        String u = uid();
        long v = member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
        String push = IdentityBridgeAuthenticationFilter.OFFLINE_PUSH_PATH, warn = IdentityBridgeAuthenticationFilter.ACCOUNT_STATUS_HEADER;
        // active: no warning
        sync.perform(post(push).header("Authorization", bearer(u))).andExpect(status().isOk()).andExpect(header().doesNotExist(warn));
        memberships.suspend(admin("ten_i1"), u, v, "left the clinic while a tablet was in the field");
        // suspended: the queued work is accepted under the user's own identity and tenant, and the device is told
        sync.perform(post(push).header("Authorization", bearer(u)).header("X-Tenant-Id", "ten_i2")).andExpect(status().isOk()).andExpect(header().string(warn, "suspended"))
                .andExpect(jsonPath("$.tenant").value("ten_i1")).andExpect(jsonPath("$.actor").value(u));
        // ... and NOTHING else: no pull, no other method, no look-alike path, no other API
        sync.perform(get("/api/v1/sync/pull").header("Authorization", bearer(u))).andExpect(status().isForbidden()).andExpect(header().doesNotExist(warn));
        sync.perform(put(push).header("Authorization", bearer(u))).andExpect(status().isForbidden());
        sync.perform(get(push).header("Authorization", bearer(u))).andExpect(status().isForbidden());
        for (String path : List.of(push + "/", push + "/extra", push + "x", push + ";a=b", "/api/v1/sync/push/../pull", "/api/v1/sync", "/API/V1/SYNC/PUSH"))
            sync.perform(post(path).header("Authorization", bearer(u))).andExpect(status().isForbidden());
        sync.perform(get("/api/v1/platform/identity/me").header("Authorization", bearer(u))).andExpect(status().isForbidden());
        // the account is kept, never deleted: reactivation restores everything
        assertThat(memberships.get(admin("ten_i1"), u).status()).isEqualTo("suspended");
        memberships.reactivate(admin("ten_i1"), u, v + 1, "back");
        sync.perform(get("/api/v1/sync/pull").header("Authorization", bearer(u))).andExpect(status().isOk());
        sync.perform(post(push).header("Authorization", bearer(u))).andExpect(status().isOk()).andExpect(header().doesNotExist(warn));
    }

    @Test
    void offlinePushExceptionCoversOnlySuspendedMembersOfLiveTenants() throws Exception {
        MockMvc sync = syncMvc(IdentityPolicy.defaults());
        String push = IdentityBridgeAuthenticationFilter.OFFLINE_PUSH_PATH;
        // no membership at all, or a bad token: unchanged
        sync.perform(post(push).header("Authorization", bearer(uid()))).andExpect(status().isForbidden());
        sync.perform(post(push).header("Authorization", "Bearer garbage")).andExpect(status().isUnauthorized());
        // no bearer: no context is invented (in the real chain this is a 401, see IdentitySecurityChainTest)
        assertThatThrownBy(() -> sync.perform(post(push))).hasRootCauseInstanceOf(com.opeshealth.platform.application.TenantContextMissingException.class);
        String u = uid();
        long v = member("ten_i4", u, Set.of("clinician"), Set.of());
        memberships.suspend(admin("ten_i4"), u, v, "x");
        String expired = "Bearer " + token(google, u, clock.instant().minusSeconds(7200), null);
        sync.perform(post(push).header("Authorization", expired)).andExpect(status().isUnauthorized());
        sync.perform(post(push).header("Authorization", "Bearer " + token(google, u, clock.instant(), b -> b.claim("tenant_id", "ten_i2")))).andExpect(status().isForbidden());
        sync.perform(post(push).header("Authorization", bearer(u))).andExpect(status().isOk());
        // a deprovisioned tenant stays closed, also for this route
        owner.update("insert into platform.cp_subscriptions (tenant_id, plan_id, status, monthly_fee_xaf, billing_cycle, updated_at, updated_by) "
                + "select 'ten_i4', (select plan_id from platform.cp_plans limit 1), 'deprovisioned', 0, 'monthly', now(), 'test'");
        sync.perform(post(push).header("Authorization", bearer(u))).andExpect(status().isForbidden());
        // the owner can switch the exception off: then a suspended user is refused everywhere
        String w = uid();
        long vw = member("ten_i1", w, Set.of("clinician"), Set.of());
        memberships.suspend(admin("ten_i1"), w, vw, "x");
        syncMvc(new IdentityPolicy(null, null, null, false)).perform(post(push).header("Authorization", bearer(w))).andExpect(status().isForbidden());
        sync.perform(post(push).header("Authorization", bearer(w))).andExpect(status().isOk());
    }

    // ---- option B: exchange ---------------------------------------------------------------------------------------------------------------

    @Test
    void tokenExchangeIssuesAShortLivedBearerThatFollowsTheMembership() throws Exception {
        BackendTokens tokens = new BackendTokenService("synthetic-exchange-secret-0123456789abcdef", clock, Duration.ofMinutes(5));
        TokenExchangeService exchange = new TokenExchangeService(verifier, new MembershipClaimMapper(repo, IdentityPolicy.defaults()), tokens);
        IdentityBridge b = IdentityBridgeFactory.exchange(tokens, repo, IdentityPolicy.defaults());
        MockMvc xmvc = MockMvcBuilders.standaloneSetup(new TokenExchangeController(exchange), new IdentityController(loginRoles)).setControllerAdvice(new IdentityProblemAdvice())
                .addFilters(new IdentityBridgeAuthenticationFilter(b)).build();
        String u = uid();
        long v = member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
        // upstream token refused -> 401; verified but no membership -> 403; both with the fixed bodies
        xmvc.perform(post(TokenExchangeController.PATH).contentType(MediaType.APPLICATION_JSON).content("{\"subjectToken\":\"garbage\"}")).andExpect(status().isUnauthorized());
        xmvc.perform(post(TokenExchangeController.PATH).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
        xmvc.perform(post(TokenExchangeController.PATH).contentType(MediaType.APPLICATION_JSON).content("{\"subjectToken\":\"" + token(google, uid(), clock.instant(), null) + "\"}"))
                .andExpect(status().isForbidden());
        String res = xmvc.perform(post(TokenExchangeController.PATH).contentType(MediaType.APPLICATION_JSON).content("{\"subjectToken\":\"" + token(google, u, clock.instant(), null) + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tokenType").value("Bearer")).andExpect(jsonPath("$.expiresIn").value(300)).andReturn().getResponse().getContentAsString();
        String access = res.replaceAll(".*\"accessToken\":\"([^\"]+)\".*", "$1");
        xmvc.perform(get("/api/v1/platform/identity/me").header("Authorization", "Bearer " + access)).andExpect(status().isOk()).andExpect(jsonPath("$.tenantId").value("ten_i1"))
                .andExpect(jsonPath("$.roles[0]").value("clinician"));
        // in exchange mode the raw Firebase token is NOT a bearer for the API
        xmvc.perform(get("/api/v1/platform/identity/me").header("Authorization", bearer(u))).andExpect(status().isUnauthorized());
        // any membership change bumps the version: the old backend token is stale (401 -> the client exchanges again)
        memberships.setFacilities(admin("ten_i1"), u, v, List.of("fac_a1", "fac_a2"), "second site");
        refused(() -> b.authenticate(access), Reason.STALE_MEMBERSHIP);
        String access2 = exchange.exchange(token(google, u, clock.instant(), null)).token();
        assertThat(b.authenticate(access2).allowedFacilityIds()).containsExactlyInAnyOrder("fac_a1", "fac_a2");
        // suspension kills the backend token at once (the version moved)
        memberships.suspend(admin("ten_i1"), u, v + 1, "left");
        assertThatThrownBy(() -> b.authenticate(access2)).isInstanceOf(IdentityException.class);
        // owner decision: a suspended user can still obtain a bearer, but it opens the offline push route and nothing else
        String access3 = exchange.exchange(token(google, u, clock.instant(), null)).token();
        refused(() -> b.authenticate(access3), Reason.USER_INACTIVE);
        assertThat(b.authenticateForOfflinePush(access3).actorId()).isEqualTo(u);
        // with the switch on "refuse" the exchange itself is refused
        IdentityPolicy refuse = new IdentityPolicy(null, null, null, false);
        TokenExchangeService strict = new TokenExchangeService(verifier, new MembershipClaimMapper(repo, refuse), tokens);
        refused(() -> strict.exchange(token(google, u, clock.instant(), null)), Reason.USER_INACTIVE);
        refused(() -> IdentityBridgeFactory.exchange(tokens, repo, refuse).authenticateForOfflinePush(access3), Reason.USER_INACTIVE);
    }
}
