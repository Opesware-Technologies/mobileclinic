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
import com.opeshealth.platform.api.TokenExchangeController;
import com.opeshealth.platform.application.RoleCatalogueService;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.identity.BackendTokens;
import com.opeshealth.platform.application.identity.IdentityAdminException;
import com.opeshealth.platform.application.identity.IdentityAdminException.Kind;
import com.opeshealth.platform.application.identity.IdentityAdminService;
import com.opeshealth.platform.application.identity.IdentityAdminService.NewUser;
import com.opeshealth.platform.application.identity.IdentityAdminService.UserView;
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
 * Membership side of the identity bridge on real PostgreSQL as the NOBYPASSRLS app role (docs/IDENTITY_THREAT_MODEL.md T12-T27):
 * tenant, facilities and roles come only from the server-side table; disabled users and deprovisioned tenants fail closed; RLS read and
 * write isolation; append-only history; admin escalation guards; HTTP with the real authentication filter. Tokens are signed with a
 * key generated here and verified through a fake JWKS fetcher (no network).
 */
class IdentityMembershipTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static JdbcTemplate ownerTx; // same owner role, on a transaction-aware single connection
    private static RlsTenantScopedTransactions tx;
    private static JdbcIdentityRepository repo;
    private static RoleCatalogueService catalogue;
    private static IdentityAdminService service;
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
        ownerTx = owner; // DataSourceTransactionManager binds the connection per transaction for this same DataSource
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("id_login", "postgres"), "id_login", "x");
        app = new JdbcTemplate(ds);
        DataSourceTransactionManager tm = new DataSourceTransactionManager(ds);
        tx = new RlsTenantScopedTransactions(tm, app);
        repo = new JdbcIdentityRepository(app, tm);
        clock = new MutableClock(T0);
        catalogue = new RoleCatalogueService(tx, new JdbcRoleRepository(app), clock);
        service = new IdentityAdminService(tx, repo, catalogue, catalogue, IdentityPolicy.defaults(), ISSUER, clock);
        google = newKey("kid-google-1");
        verifier = new FirebaseTokenVerifier(PROJECT, new CachingJwksSource(new FakeFetcher(jwks(google)), JWKS_URI, IdentityBridgeFactory.JWKS_HOSTS, clock, Duration.ofHours(1),
                Duration.ofSeconds(60), Duration.ofHours(24)), clock, Duration.ofSeconds(60));
        bridge = IdentityBridgeFactory.firebase(verifier, repo, IdentityPolicy.defaults());
        mvc = MockMvcBuilders.standaloneSetup(new IdentityController(service)).setControllerAdvice(new IdentityProblemAdvice())
                .addFilters(new IdentityBridgeAuthenticationFilter(bridge)).build();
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

    private static UserView member(String tenant, String subject, Set<String> roles, Set<String> facilities) {
        return service.create(admin(tenant), new NewUser(subject, "Synthetic " + subject, roles, facilities, "test"));
    }

    private static String bearer(String subject) { return "Bearer " + token(google, subject, clock.instant(), null); }

    /** Owner-role SQL inside ONE transaction bound to a tenant (FORCE RLS applies to the owner too; the setting must not outlive the transaction). */
    private static <T> T asOwner(String tenant, java.util.function.Supplier<T> work) {
        return new org.springframework.transaction.support.TransactionTemplate(new DataSourceTransactionManager(pg.getPostgresDatabase())).execute(st -> {
            ownerTx.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant);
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
        assertThatThrownBy(r::run).isInstanceOfSatisfying(IdentityAdminException.class, e -> assertThat(e.kind()).isEqualTo(kind));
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
    }

    @Test
    void verifiedTokenWithoutMembershipIsForbidden() {
        // any Google account can obtain a valid Firebase token; without a membership row it gets nothing (no default tenant, no auto-provisioning)
        refused(() -> bridge.authenticate(token(google, uid(), clock.instant(), null)), Reason.NO_MEMBERSHIP);
        assertThat(owner.queryForObject("select count(*) from platform.identity_users where label is null and created_by = 'auto'", Integer.class)).isZero();
    }

    @Test
    void rolesInTheFirebaseTokenAreIgnored() {
        String u = uid();
        member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
        TenantContext ctx = bridge.authenticate(token(google, u, clock.instant(), b -> b.claim("role", "admin").claim("roles", List.of("admin", "saas_admin"))
                .claim("realm_access", Map.of("roles", List.of("admin", "saas_admin", "platform_admin"))).claim("allowed_facility_ids", List.of("*", "fac_a2", "fac_b1")).claim("admin", true)));
        assertThat(ctx.roles()).containsExactly("clinician");
        assertThat(ctx.allowedFacilityIds()).containsExactly("fac_a1");
    }

    @Test
    void conflictingTenantClaimIsRejected() {
        String u = uid();
        member("ten_i1", u, Set.of("clinician"), Set.of());
        // tenant switching through a (signed) custom claim: not an override, a refusal
        refused(() -> bridge.authenticate(token(google, u, clock.instant(), b -> b.claim("tenant_id", "ten_i2"))), Reason.TENANT_CLAIM_CONFLICT);
        refused(() -> bridge.authenticate(token(google, u, clock.instant(), b -> b.claim("tenant_id", List.of("ten_i1", "ten_i2")))), Reason.TENANT_CLAIM_CONFLICT);
        assertThat(bridge.authenticate(token(google, u, clock.instant(), b -> b.claim("tenant_id", "ten_i1"))).tenantId()).isEqualTo("ten_i1");
    }

    @Test
    void disabledAndSuspendedUsersFailClosed() {
        for (String status : List.of("suspended", "disabled")) {
            String u = uid();
            UserView v = member("ten_i1", u, Set.of("admin"), Set.of("*"));
            assertThat(bridge.authenticate(token(google, u, clock.instant(), null)).roles()).containsExactly("admin");
            service.setStatus(admin("ten_i1"), v.userId(), status, v.version(), "left the clinic");
            refused(() -> bridge.authenticate(token(google, u, clock.instant(), null)), Reason.USER_INACTIVE);
        }
    }

    @Test
    void disableTakesEffectOnTheNextRequest() {
        String u = uid();
        UserView v = member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
        String sameToken = token(google, u, clock.instant(), null); // still valid for almost an hour
        assertThat(bridge.authenticate(sameToken).tenantId()).isEqualTo("ten_i1");
        UserView off = service.setStatus(admin("ten_i1"), v.userId(), "disabled", v.version(), "device lost");
        refused(() -> bridge.authenticate(sameToken), Reason.USER_INACTIVE);
        service.setStatus(admin("ten_i1"), v.userId(), "active", off.version(), "device found");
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
        // suspended: allowed by default (owner decision R11), blocked when the owner configures it
        owner.update("update platform.cp_subscriptions set status = 'suspended' where tenant_id = 'ten_i3'");
        assertThat(bridge.authenticate(token(google, u, clock.instant(), null)).tenantId()).isEqualTo("ten_i3");
        IdentityBridge strict = IdentityBridgeFactory.firebase(verifier, repo, new IdentityPolicy(Set.of("deprovisioned", "suspended"), null, null));
        refused(() -> strict.authenticate(token(google, u, clock.instant(), null)), Reason.TENANT_BLOCKED);
        owner.update("update platform.cp_subscriptions set status = 'deprovisioned' where tenant_id = 'ten_i3'");
        refused(() -> bridge.authenticate(token(google, u, clock.instant(), null)), Reason.TENANT_BLOCKED);
        // the status function answers only for the tenant bound to the transaction
        assertThat(tx.execute(admin("ten_i1"), () -> app.queryForObject("select platform.identity_tenant_status()", String.class))).isNull();
        assertThat(app.queryForObject("select platform.identity_tenant_status()", String.class)).as("no tenant bound").isNull();
    }

    @Test
    void staleFacilityIdIsDroppedAtResolution() {
        String u = uid();
        UserView v = member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
        // a row written around the service (owner SQL, a future bug) naming another tenant's facility and a non-existent one
        asOwner("ten_i1", () -> owner.update("update platform.identity_users set facility_ids = '{fac_a1,fac_b1,fac_ghost}', version = version + 1 where user_id = ?::uuid", v.userId()));
        assertThat(bridge.authenticate(token(google, u, clock.instant(), null)).allowedFacilityIds()).containsExactly("fac_a1");
    }

    @Test
    void platformAdminOnlyFromThePlatformTenant() {
        String clinic = uid(), platform = uid();
        for (String[] r : new String[][] {{"ten_i1", clinic}, {"ten_platform", platform}})
            asOwner(r[0], () -> owner.update("insert into platform.identity_users (tenant_id, user_id, issuer, subject, status, login_roles, facility_ids, created_at, created_by, updated_at, updated_by) "
                    + "values (?, gen_random_uuid(), ?, ?, 'active', '{admin,platform_admin}', '{*}', now(), 'owner-sql', now(), 'owner-sql')", r[0], ISSUER, r[1]));
        assertThat(bridge.authenticate(token(google, platform, clock.instant(), null)).roles()).as("unset platform tenant: nobody").containsExactly("admin");
        IdentityBridge configured = IdentityBridgeFactory.firebase(verifier, repo, new IdentityPolicy(null, "ten_platform", null));
        assertThat(configured.authenticate(token(google, platform, clock.instant(), null)).roles()).containsExactlyInAnyOrder("admin", "platform_admin");
        assertThat(configured.authenticate(token(google, clinic, clock.instant(), null)).roles()).as("a clinic membership never yields platform_admin").containsExactly("admin");
    }

    @Test
    void brokeredKeycloakTokenUsesTheMembershipWhenConfigured() {
        // option C hardened: Keycloak verified the token, the table still decides; the token's tenant_id must agree
        String sub = uid(), iss = "https://keycloak.example/realms/opes";
        IdentityAdminService kcAdmin = new IdentityAdminService(tx, repo, catalogue, catalogue, IdentityPolicy.defaults(), iss, clock);
        kcAdmin.create(admin("ten_i1"), new NewUser(sub, null, Set.of("clinician"), Set.of("fac_a2"), null));
        BrokeredJwtMapper mapper = new BrokeredJwtMapper(new MembershipClaimMapper(repo, IdentityPolicy.defaults()));
        Jwt ok = Jwt.withTokenValue("t").header("alg", "RS256").issuer(iss).subject(sub).claim("tenant_id", "ten_i1").claim("realm_access", Map.of("roles", List.of("admin")))
                .claim("allowed_facility_ids", List.of("*")).build();
        TenantContext ctx = mapper.toContext(ok);
        assertThat(ctx.roles()).as("realm roles are not the authority in membership mode").containsExactly("clinician");
        assertThat(ctx.allowedFacilityIds()).containsExactly("fac_a2");
        Jwt switching = Jwt.withTokenValue("t").header("alg", "RS256").issuer(iss).subject(sub).claim("tenant_id", "ten_i2").build();
        refused(() -> mapper.toContext(switching), Reason.TENANT_CLAIM_CONFLICT);
        // the same subject string under ANOTHER issuer is a different identity
        Jwt otherIssuer = Jwt.withTokenValue("t").header("alg", "RS256").issuer("https://other-idp.example/realms/x").subject(sub).claim("tenant_id", "ten_i1").build();
        refused(() -> mapper.toContext(otherIssuer), Reason.NO_MEMBERSHIP);
        refused(() -> bridge.authenticate(token(google, sub, clock.instant(), null)), Reason.NO_MEMBERSHIP);
    }

    // ---- one identity, one tenant; RLS ----------------------------------------------------------------------------------------------------

    @Test
    void subjectCannotBelongToTwoTenants() {
        String u = uid();
        member("ten_i1", u, Set.of("clinician"), Set.of());
        denied(() -> member("ten_i2", u, Set.of("admin"), Set.of("*")), Kind.CONFLICT);
        denied(() -> member("ten_i1", u, Set.of("admin"), Set.of("*")), Kind.CONFLICT);
        // even owner SQL cannot register a subject twice
        raises(() -> asOwner("ten_i2", () -> owner.update("insert into platform.identity_users (tenant_id, user_id, issuer, subject, status, created_at, created_by, updated_at, updated_by) "
                + "values ('ten_i2', gen_random_uuid(), ?, ?, 'active', now(), 'o', now(), 'o')", ISSUER, u)), "identity_users_subject_uq");
        assertThat(bridge.authenticate(token(google, u, clock.instant(), null)).tenantId()).isEqualTo("ten_i1");
    }

    @Test
    void duplicateSubjectAnswersGeneric409() throws Exception {
        String u = uid();
        member("ten_i1", u, Set.of("clinician"), Set.of());
        String adminB = uid();
        member("ten_i2", adminB, Set.of("admin"), Set.of("*"));
        mvc.perform(post("/api/v1/platform/identity/users").header("Authorization", bearer(adminB)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"" + u + "\",\"roles\":[\"clinician\"],\"facilityIds\":[]}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("this subject is already registered"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("ten_i1"))));
    }

    @Test
    void rlsIsolatesMembershipReadAndWrite() {
        String a = uid(), b = uid();
        UserView ua = member("ten_i1", a, Set.of("clinician"), Set.of("fac_a1"));
        UserView ub = member("ten_i2", b, Set.of("clinician"), Set.of("fac_b1"));
        // service level
        assertThat(service.list(admin("ten_i1"), null, null, 200).items()).extracting(UserView::subject).contains(a).doesNotContain(b);
        denied(() -> service.get(admin("ten_i1"), ub.userId()), Kind.NOT_FOUND);
        denied(() -> service.setStatus(admin("ten_i1"), ub.userId(), "disabled", ub.version(), "cross-tenant attempt"), Kind.NOT_FOUND);
        denied(() -> service.history(admin("ten_i1"), ub.userId(), null, 10), Kind.NOT_FOUND);
        // raw SQL as the app role bound to tenant 1
        tx.execute(admin("ten_i1"), () -> {
            assertThat(app.queryForObject("select count(*) from platform.identity_users where tenant_id = 'ten_i2'", Integer.class)).isZero();
            assertThat(app.queryForObject("select count(*) from platform.identity_membership_events where tenant_id = 'ten_i2'", Integer.class)).isZero();
            assertThat(app.update("update platform.identity_users set status = 'disabled', version = version + 1 where user_id = ?::uuid", ub.userId())).isZero();
            return null;
        });
        raises(() -> tx.execute(admin("ten_i1"), () -> app.update(
                "insert into platform.identity_users (tenant_id, user_id, issuer, subject, status, created_at, created_by, updated_at, updated_by) values ('ten_i2', gen_random_uuid(), ?, ?, 'active', now(), 'x', now(), 'x')",
                ISSUER, uid())), "row-level security");
        raises(() -> tx.execute(admin("ten_i1"), () -> app.update(
                "insert into platform.identity_membership_events (event_id, tenant_id, user_id, action, status, login_roles, facility_ids, version, actor_id, occurred_at) "
                        + "values (gen_random_uuid(), 'ten_i2', ?::uuid, 'status_changed', 'disabled', '{}', '{}', 99, 'x', now())", ub.userId())), "row-level security");
        // no tenant bound: nothing at all
        assertThat(app.queryForObject("select count(*) from platform.identity_users", Integer.class)).isZero();
        assertThat(app.queryForObject("select count(*) from platform.identity_membership_events", Integer.class)).isZero();
        assertThat(ua.userId()).isNotEqualTo(ub.userId());
    }

    @Test
    void lookupPolicyExposesOnlyTheVerifiedSubject() {
        String a = uid(), b = uid();
        member("ten_i1", a, Set.of("clinician"), Set.of());
        member("ten_i2", b, Set.of("clinician"), Set.of());
        new org.springframework.transaction.support.TransactionTemplate(new DataSourceTransactionManager(app.getDataSource())).executeWithoutResult(s -> {
            app.queryForObject("select set_config('app.identity_issuer', ?, true)", String.class, ISSUER);
            assertThat(app.queryForObject("select count(*) from platform.identity_users", Integer.class)).as("issuer alone exposes nothing").isZero();
            app.queryForObject("select set_config('app.identity_subject', ?, true)", String.class, a);
            assertThat(app.queryForList("select subject from platform.identity_users", String.class)).containsExactly(a);
            assertThat(app.queryForObject("select count(*) from platform.identity_membership_events", Integer.class)).as("history is not part of the lookup").isZero();
            // the lookup policy is SELECT-only: it never authorises a write
            assertThat(app.update("update platform.identity_users set status = 'disabled', version = version + 1 where subject = ?", a)).isZero();
        });
        assertThat(app.queryForObject("select count(*) from platform.identity_users", Integer.class)).as("settings were transaction-local").isZero();
        assertThat(repo.resolve(ISSUER, a)).isPresent();
        assertThat(repo.resolve(ISSUER, a + "x")).isEmpty();
        assertThat(repo.resolve(ISSUER + "x", a)).isEmpty();
        assertThat(repo.resolve("", "")).isEmpty();
    }

    // ---- admin guards ---------------------------------------------------------------------------------------------------------------------

    @Test
    void nonAdminIsForbidden() {
        UserView v = member("ten_i1", uid(), Set.of("clinician"), Set.of());
        for (Set<String> roles : List.of(Set.<String>of(), Set.of("clinician"), Set.of("saas_admin"), Set.of("patient", "research_officer"), Set.of("platform_admin"))) {
            TenantContext ctx = new TenantContext("ten_i1", Set.of("*"), "someone", roles, true);
            denied(() -> service.list(ctx, null, null, 10), Kind.FORBIDDEN);
            denied(() -> service.get(ctx, v.userId()), Kind.FORBIDDEN);
            denied(() -> service.history(ctx, v.userId(), null, 10), Kind.FORBIDDEN);
            denied(() -> service.create(ctx, new NewUser(uid(), null, Set.of("clinician"), Set.of(), null)), Kind.FORBIDDEN);
            denied(() -> service.setStatus(ctx, v.userId(), "disabled", v.version(), "x"), Kind.FORBIDDEN);
            denied(() -> service.setAccess(ctx, v.userId(), Set.of("admin"), Set.of("*"), v.version(), "x"), Kind.FORBIDDEN);
        }
    }

    @Test
    void adminCannotGrantPlatformRoles() {
        for (String r : List.of("saas_admin", "platform_admin", "fhir_partner", "research_officer", "patient"))
            denied(() -> member("ten_i1", uid(), Set.of("clinician", r), Set.of()), Kind.FORBIDDEN);
        denied(() -> member("ten_i1", uid(), Set.of("root"), Set.of()), Kind.INVALID);
        UserView v = member("ten_i1", uid(), Set.of("clinician"), Set.of());
        denied(() -> service.setAccess(admin("ten_i1"), v.userId(), Set.of("clinician", "saas_admin"), Set.of(), v.version(), "escalate"), Kind.FORBIDDEN);
        // a role set by the owner can neither be added to another user nor stripped by a tenant admin, but the rest of the access can change
        String s = uid();
        String id = asOwner("ten_i1", () -> owner.queryForObject("insert into platform.identity_users (tenant_id, user_id, issuer, subject, status, login_roles, created_at, created_by, updated_at, updated_by) "
                + "values ('ten_i1', gen_random_uuid(), ?, ?, 'active', '{saas_admin,clinician}', now(), 'owner-sql', now(), 'owner-sql') returning user_id::text", String.class, ISSUER, s));
        denied(() -> service.setAccess(admin("ten_i1"), id, Set.of("clinician"), Set.of(), 1L, "strip"), Kind.FORBIDDEN);
        assertThat(service.setAccess(admin("ten_i1"), id, Set.of("saas_admin", "admin"), Set.of("fac_a1"), 1L, "re-scope").roles()).containsExactly("admin", "saas_admin");
    }

    @Test
    void adminCannotChangeItself() {
        String me = uid();
        UserView v = member("ten_i1", me, Set.of("admin"), Set.of("fac_a1"));
        TenantContext self = new TenantContext("ten_i1", Set.of("*"), me, Set.of("admin"), true);
        denied(() -> service.setAccess(self, v.userId(), Set.of("admin"), Set.of("*"), v.version(), "widen myself"), Kind.FORBIDDEN);
        denied(() -> service.setStatus(self, v.userId(), "suspended", v.version(), "x"), Kind.FORBIDDEN);
        denied(() -> service.create(self, new NewUser(me, null, Set.of("admin"), Set.of("*"), null)), Kind.FORBIDDEN);
        UserView off = service.setStatus(admin("ten_i1"), v.userId(), "suspended", v.version(), "suspended by a colleague");
        denied(() -> service.setStatus(self, v.userId(), "active", off.version(), "re-enable myself"), Kind.FORBIDDEN);
    }

    @Test
    void facilityScopedAdminCannotWidenScope() {
        TenantContext siteAdmin = new TenantContext("ten_i1", Set.of("fac_a1"), "site-admin", Set.of("admin"), true);
        denied(() -> service.create(siteAdmin, new NewUser(uid(), null, Set.of("clinician"), Set.of("*"), null)), Kind.FORBIDDEN);
        denied(() -> service.create(siteAdmin, new NewUser(uid(), null, Set.of("clinician"), Set.of("fac_a1", "fac_a2"), null)), Kind.FORBIDDEN);
        UserView mine = service.create(siteAdmin, new NewUser(uid(), null, Set.of("clinician"), Set.of("fac_a1"), null));
        denied(() -> service.setAccess(siteAdmin, mine.userId(), Set.of("clinician"), Set.of("fac_a2"), mine.version(), "move"), Kind.FORBIDDEN);
        UserView wide = member("ten_i1", uid(), Set.of("clinician"), Set.of("*"));
        denied(() -> service.setStatus(siteAdmin, wide.userId(), "disabled", wide.version(), "not mine to touch"), Kind.FORBIDDEN);
        denied(() -> service.setAccess(siteAdmin, wide.userId(), Set.of("clinician"), Set.of("fac_a1"), wide.version(), "narrow"), Kind.FORBIDDEN);
    }

    @Test
    void facilityOfAnotherTenantCannotBeGranted() {
        // fac_b1 exists, but in tenant 2: for tenant 1 it is simply unknown
        denied(() -> member("ten_i1", uid(), Set.of("clinician"), Set.of("fac_b1")), Kind.INVALID);
        denied(() -> member("ten_i1", uid(), Set.of("clinician"), Set.of("fac_a1", "fac_ghost")), Kind.INVALID);
        for (String bad : List.of("fac a1", "fac_a1,fac_b1", "", "fac_a1'; drop table x; --", "x".repeat(65)))
            denied(() -> member("ten_i1", uid(), Set.of("clinician"), Set.of(bad)), Kind.INVALID);
        UserView v = member("ten_i1", uid(), Set.of("clinician"), Set.of("fac_a1"));
        denied(() -> service.setAccess(admin("ten_i1"), v.userId(), Set.of("clinician"), Set.of("fac_a1", "fac_b1"), v.version(), "inject"), Kind.INVALID);
        assertThat(service.get(admin("ten_i1"), v.userId()).facilityIds()).containsExactly("fac_a1");
    }

    @Test
    void invalidInputIsRejected() {
        for (String s : new String[] {null, "", " ", "has space", "a,b", "x".repeat(129), "uid\n"})
            denied(() -> member("ten_i1", s, Set.of("clinician"), Set.of()), Kind.INVALID);
        UserView v = member("ten_i1", uid(), Set.of("clinician"), Set.of());
        denied(() -> service.setStatus(admin("ten_i1"), v.userId(), "deleted", v.version(), "x"), Kind.INVALID);
        denied(() -> service.setStatus(admin("ten_i1"), v.userId(), "disabled", null, "x"), Kind.INVALID);
        denied(() -> service.setStatus(admin("ten_i1"), v.userId(), "disabled", v.version(), " "), Kind.INVALID);
        denied(() -> service.setAccess(admin("ten_i1"), v.userId(), null, Set.of(), v.version(), "x"), Kind.INVALID);
        denied(() -> service.get(admin("ten_i1"), "not-a-uuid"), Kind.NOT_FOUND);
        denied(() -> service.list(admin("ten_i1"), "everything", null, 10), Kind.INVALID);
        denied(() -> service.list(admin("ten_i1"), null, "' or 1=1 --", 10), Kind.INVALID);
        // a deployment without a configured issuer cannot create memberships
        IdentityAdminService noIssuer = new IdentityAdminService(tx, repo, catalogue, catalogue, IdentityPolicy.defaults(), null, clock);
        denied(() -> noIssuer.create(admin("ten_i1"), new NewUser(uid(), null, Set.of("clinician"), Set.of(), null)), Kind.CONFLICT);
    }

    @Test
    void staleVersionIsAConflict() {
        UserView v = member("ten_i1", uid(), Set.of("clinician"), Set.of("fac_a1"));
        UserView v2 = service.setAccess(admin("ten_i1"), v.userId(), Set.of("clinician", "admin"), Set.of("fac_a1"), v.version(), "promoted");
        assertThat(v2.version()).isEqualTo(2);
        denied(() -> service.setStatus(admin("ten_i1"), v.userId(), "disabled", v.version(), "stale"), Kind.CONFLICT);
        // repeating the current state is a no-op: no version bump, no event
        assertThat(service.setAccess(admin("ten_i1"), v.userId(), Set.of("admin", "clinician"), Set.of("fac_a1"), v2.version(), "again").version()).isEqualTo(2);
        assertThat(service.history(admin("ten_i1"), v.userId(), null, 10).items()).hasSize(2);
    }

    @Test
    void historyIsAppendOnlyEvenForTheOwner() {
        String u = uid();
        UserView v = member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
        UserView v2 = service.setAccess(admin("ten_i1"), v.userId(), Set.of("admin"), Set.of("*"), v.version(), "promoted to director");
        service.setStatus(admin("ten_i1"), v.userId(), "suspended", v2.version(), "leave");
        var h = service.history(admin("ten_i1"), v.userId(), null, 10).items();
        assertThat(h).extracting(e -> e.action()).containsExactly("status_changed", "access_changed", "created");
        assertThat(h.get(0).actorId()).isEqualTo("boot-admin-ten_i1");
        assertThat(h.get(1).loginRoles()).containsExactly("admin");
        assertThat(h.get(1).reason()).isEqualTo("promoted to director");
        assertThat(h).extracting(e -> e.version()).containsExactly(3L, 2L, 1L);
        // app role: no UPDATE/DELETE privilege at all
        raises(() -> tx.execute(admin("ten_i1"), () -> app.update("update platform.identity_membership_events set reason = 'rewritten'")), "permission denied");
        raises(() -> tx.execute(admin("ten_i1"), () -> app.update("delete from platform.identity_membership_events")), "permission denied");
        // owner role: the trigger refuses
        raises(() -> asOwner("ten_i1", () -> owner.update("update platform.identity_membership_events set reason = 'rewritten' where user_id = ?::uuid", v.userId())), "append-only");
        raises(() -> asOwner("ten_i1", () -> owner.update("delete from platform.identity_membership_events where user_id = ?::uuid", v.userId())), "append-only");
        assertThat(service.history(admin("ten_i1"), v.userId(), null, 10).items()).hasSize(3);
        // cursor pagination, newest first
        var p1 = service.history(admin("ten_i1"), v.userId(), null, 2);
        assertThat(p1.items()).extracting(e -> e.version()).containsExactly(3L, 2L);
        assertThat(p1.nextCursor()).isEqualTo("2");
        var p2 = service.history(admin("ten_i1"), v.userId(), p1.nextCursor(), 2);
        assertThat(p2.items()).extracting(e -> e.version()).containsExactly(1L);
        assertThat(p2.nextCursor()).isNull();
        denied(() -> service.history(admin("ten_i1"), v.userId(), "1 or 1=1", 2), Kind.INVALID);
    }

    @Test
    void usersCannotBeDeletedOrMoved() {
        UserView v = member("ten_i1", uid(), Set.of("clinician"), Set.of());
        raises(() -> tx.execute(admin("ten_i1"), () -> app.update("delete from platform.identity_users where user_id = ?::uuid", v.userId())), "permission denied");
        for (String col : List.of("tenant_id = 'ten_i2'", "subject = 'someone-else'", "issuer = 'https://evil.example'", "created_by = 'nobody'"))
            raises(() -> tx.execute(admin("ten_i1"), () -> app.update("update platform.identity_users set " + col + " where user_id = ?::uuid", v.userId())), "permission denied");
        // version must move by exactly one: a write that skips the optimistic lock is refused by the trigger
        raises(() -> tx.execute(admin("ten_i1"), () -> app.update("update platform.identity_users set status = 'disabled' where user_id = ?::uuid", v.userId())), "version");
        raises(() -> asOwner("ten_i1", () -> owner.update("delete from platform.identity_users where user_id = ?::uuid", v.userId())), "never deleted");
        raises(() -> asOwner("ten_i1", () -> owner.update("update platform.identity_users set subject = 'x', version = version + 1 where user_id = ?::uuid", v.userId())), "immutable");
        raises(() -> asOwner("ten_i1", () -> owner.update("update platform.identity_users set login_roles = '{root}', version = version + 1 where user_id = ?::uuid", v.userId())), "check constraint");
        assertThat(service.get(admin("ten_i1"), v.userId()).status()).isEqualTo("active");
    }

    @Test
    void catalogueRolesAreLinkedThroughTheSameSubject() {
        String u = uid();
        UserView v = member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
        assertThat(v.catalogueRoles()).isEmpty();
        // the caller holds every permission of triage_nurse (none), so the D142 guard lets it grant that role
        catalogue.grantRole(admin("ten_i1"), u, "triage_nurse", "nurse at site A");
        assertThat(service.get(admin("ten_i1"), v.userId()).catalogueRoles()).containsExactly("triage_nurse");
        // and the bridged context reaches the catalogue: legacy marker from the login role, matrix permission through the role map
        TenantContext ctx = bridge.authenticate(token(google, u, clock.instant(), null));
        assertThat(catalogue.effectivePermissions(ctx)).contains("legacy.role.clinician", "clinical_consult").doesNotContain("legacy.role.admin", "manage_hr");
        var me = service.me(ctx);
        assertThat(me.tenantId()).isEqualTo("ten_i1");
        assertThat(me.facilityIds()).containsExactly("fac_a1");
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
        UserView v = member("ten_i1", off, Set.of("admin"), Set.of("*"));
        service.setStatus(admin("ten_i1"), v.userId(), "disabled", v.version(), "x");
        String body403 = null;
        for (String sub : List.of(stranger, off)) {
            String body = mvc.perform(get("/api/v1/platform/identity/me").header("Authorization", bearer(sub))).andExpect(status().isForbidden()).andReturn().getResponse().getContentAsString();
            if (body403 == null) body403 = body;
            assertThat(body).as("unknown and disabled subjects are indistinguishable").isEqualTo(body403).doesNotContain(sub);
        }
    }

    @Test
    void tenantHeaderIsIgnored() throws Exception {
        String a = uid();
        member("ten_i1", a, Set.of("admin"), Set.of("*"));
        String b = uid();
        UserView other = member("ten_i2", b, Set.of("clinician"), Set.of("fac_b1"));
        // every client-controlled place a tenant or facility could be smuggled in
        mvc.perform(get("/api/v1/platform/identity/me").header("Authorization", bearer(a)).header("X-Tenant-Id", "ten_i2").header("X-Tenant", "ten_i2").header("X-Facility-Id", "fac_b1")
                        .header("X-Opes-Tenant", "ten_i2").header("X-User-Role", "saas_admin").param("tenantId", "ten_i2").param("tenant_id", "ten_i2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tenantId").value("ten_i1")).andExpect(jsonPath("$.roles[0]").value("admin")).andExpect(jsonPath("$.roles.length()").value(1));
        mvc.perform(get("/api/v1/platform/identity/users").header("Authorization", bearer(a)).header("X-Tenant-Id", "ten_i2").param("tenantId", "ten_i2"))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(b))));
        mvc.perform(get("/api/v1/platform/identity/users/" + other.userId()).header("Authorization", bearer(a)).header("X-Tenant-Id", "ten_i2")).andExpect(status().isNotFound());
        // a body naming another tenant creates the user in the CALLER's tenant
        String n = uid();
        mvc.perform(post("/api/v1/platform/identity/users").header("Authorization", bearer(a)).header("X-Tenant-Id", "ten_i2").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"" + n + "\",\"tenantId\":\"ten_i2\",\"tenant_id\":\"ten_i2\",\"issuer\":\"https://evil.example\",\"roles\":[\"clinician\"],\"facilityIds\":[\"fac_a1\"]}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("active"));
        assertThat(owner.queryForObject("select tenant_id || '|' || issuer from platform.identity_users where subject = ?", String.class, n)).isEqualTo("ten_i1|" + ISSUER);
        mvc.perform(post("/api/v1/platform/identity/users").header("Authorization", bearer(a)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"" + uid() + "\",\"roles\":[\"clinician\"],\"facilityIds\":[\"fac_b1\"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void httpManagementRoundTrip() throws Exception {
        String adminSub = uid(), nurse = uid();
        member("ten_i1", adminSub, Set.of("admin"), Set.of("*"));
        String created = mvc.perform(post("/api/v1/platform/identity/users").header("Authorization", bearer(adminSub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"" + nurse + "\",\"label\":\"Synthetic Nurse\",\"roles\":[\"clinician\"],\"facilityIds\":[\"fac_a1\"],\"reason\":\"onboarding\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.version").value(1)).andExpect(jsonPath("$.createdBy").value(adminSub)).andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"userId\":\"([^\"]+)\".*", "$1");
        mvc.perform(get("/api/v1/platform/identity/me").header("Authorization", bearer(nurse))).andExpect(status().isOk()).andExpect(jsonPath("$.facilityIds[0]").value("fac_a1"));
        // the nurse is not an admin
        mvc.perform(get("/api/v1/platform/identity/users").header("Authorization", bearer(nurse))).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/platform/identity/users/" + id + "/status").header("Authorization", bearer(nurse)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"active\",\"version\":1,\"reason\":\"self\"}")).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/platform/identity/users/" + id + "/access").header("Authorization", bearer(adminSub)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\":[\"clinician\"],\"facilityIds\":[\"fac_a1\",\"fac_a2\"],\"version\":1,\"reason\":\"covers both sites\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
        mvc.perform(put("/api/v1/platform/identity/users/" + id + "/access").header("Authorization", bearer(adminSub)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\":[\"clinician\"],\"facilityIds\":[],\"version\":1,\"reason\":\"stale\"}")).andExpect(status().isConflict());
        mvc.perform(put("/api/v1/platform/identity/users/" + id + "/status").header("Authorization", bearer(adminSub)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"disabled\",\"version\":2,\"reason\":\"left\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("disabled"));
        mvc.perform(get("/api/v1/platform/identity/me").header("Authorization", bearer(nurse))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/platform/identity/users/" + id + "/history").header("Authorization", bearer(adminSub))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3)).andExpect(jsonPath("$.items[0].action").value("status_changed")).andExpect(jsonPath("$.items[0].actorId").value(adminSub));
        mvc.perform(get("/api/v1/platform/identity/users").param("status", "disabled").header("Authorization", bearer(adminSub))).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(nurse)));
    }

    @Test
    void apiKeysCannotReachIdentityRoutes() {
        for (String p : List.of("/api/v1/platform/identity/me", "/api/v1/platform/identity/users", "/api/v1/platform/identity/users/x/status", "/api/v1/platform/identity/users/x/access",
                "/api/v1/platform/identity/users/x/history", TokenExchangeController.PATH))
            assertThat(ApiProducts.productFor(p)).as(p).isEmpty();
    }

    // ---- option B: exchange ---------------------------------------------------------------------------------------------------------------

    @Test
    void tokenExchangeIssuesAShortLivedBearerThatFollowsTheMembership() throws Exception {
        BackendTokens tokens = new BackendTokenService("synthetic-exchange-secret-0123456789abcdef", clock, Duration.ofMinutes(5));
        TokenExchangeService exchange = new TokenExchangeService(verifier, new MembershipClaimMapper(repo, IdentityPolicy.defaults()), tokens);
        IdentityBridge b = IdentityBridgeFactory.exchange(tokens, repo, IdentityPolicy.defaults());
        MockMvc xmvc = MockMvcBuilders.standaloneSetup(new TokenExchangeController(exchange), new IdentityController(service)).setControllerAdvice(new IdentityProblemAdvice())
                .addFilters(new IdentityBridgeAuthenticationFilter(b)).build();
        String u = uid();
        UserView v = member("ten_i1", u, Set.of("clinician"), Set.of("fac_a1"));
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
        // an access change bumps the membership version: the old backend token is stale (401 -> the client exchanges again)
        UserView v2 = service.setAccess(admin("ten_i1"), v.userId(), Set.of("clinician"), Set.of("fac_a1", "fac_a2"), v.version(), "second site");
        refused(() -> b.authenticate(access), Reason.STALE_MEMBERSHIP);
        String access2 = exchange.exchange(token(google, u, clock.instant(), null)).token();
        assertThat(b.authenticate(access2).allowedFacilityIds()).containsExactlyInAnyOrder("fac_a1", "fac_a2");
        // disabling kills the backend token at once and blocks a new exchange
        service.setStatus(admin("ten_i1"), v.userId(), "disabled", v2.version(), "left");
        assertThatThrownBy(() -> b.authenticate(access2)).isInstanceOf(IdentityException.class);
        refused(() -> exchange.exchange(token(google, u, clock.instant(), null)), Reason.USER_INACTIVE);
    }
}
