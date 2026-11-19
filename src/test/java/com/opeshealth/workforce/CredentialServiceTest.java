package com.opeshealth.workforce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.workforce.api.StaffCredentialsController;
import com.opeshealth.workforce.api.WorkforceProblemAdvice;
import com.opeshealth.workforce.application.CredentialService;
import com.opeshealth.workforce.application.CredentialService.CredentialInput;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.Credentials.Status;
import com.opeshealth.workforce.infrastructure.JdbcCredentialRepository;
import com.opeshealth.workforce.infrastructure.OutboxWorkforceEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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

/** Staff credential register (module 70, D1390) on real PostgreSQL as the NOBYPASSRLS app role. */
class CredentialServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static CredentialService svc;
    private static MockMvc mvc;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2031-03-01T10:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2031, 3, 1);

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(CredentialServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cr_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_c' || g, 'C' || g FROM generate_series(1, 6) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_c5','api.workforce',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cr_login", "postgres"), "cr_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        svc = new CredentialService(tx, new JdbcCredentialRepository(app), new OutboxWorkforceEvents(app), new JdbcIdempotencyKeys(app), CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new StaffCredentialsController(svc, flags)).setControllerAdvice(new WorkforceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role, Set.of(role), false); }
    private static CredentialInput in(String staff, String number, LocalDate expires) { return new CredentialInput(null, staff, "council-registration", number, "Issuer X", TODAY.minusYears(1), expires, null); }
    private static WorkforceException fail(Runnable r) {
        try { r.run(); } catch (WorkforceException e) { return e; }
        throw new AssertionError("expected WorkforceException");
    }

    @Test
    void registerIsIdempotentValidatedAndRoleCheckedFirst() {
        var a = ctx("ten_c1", "admin");
        var c = svc.register(a, in("s1", "N1", TODAY.plusDays(10)), "k1");
        assertThat(svc.register(a, in("s1", "N1", TODAY.plusDays(10)), "k1").id()).isEqualTo(c.id());
        assertThat(fail(() -> svc.register(a, in("s1", "N2", TODAY.plusDays(10)), "k1")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.register(a, in("s1", "N1", TODAY.plusDays(10)), "k2")).kind()).isEqualTo(Kind.INVALID);          // duplicate identity
        assertThat(fail(() -> svc.register(a, in("s1", "N3", TODAY.minusYears(5)), "k3")).kind()).isEqualTo(Kind.INVALID);          // expiry before issue
        assertThat(fail(() -> svc.register(a, in(" ", "N4", null), "k4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.register(ctx("ten_c1", "clinician"), in("s9", "N9", null), "k5")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(svc.get(ctx("ten_c1", "clinician"), c.id()).version()).isEqualTo(1);
    }

    @Test
    void expiringReportUsesTheCallersWindowAndSkipsInactive() {
        var a = ctx("ten_c2", "admin");
        svc.register(a, in("s1", "E1", TODAY.minusDays(3)), "e1");          // already expired
        svc.register(a, in("s2", "E2", TODAY.plusDays(30)), "e2");
        svc.register(a, in("s3", "E3", TODAY.plusDays(90)), "e3");
        svc.register(a, in("s4", "E4", null), "e4");                        // no expiry
        var sus = svc.register(a, in("s5", "E5", TODAY.plusDays(1)), "e5");
        svc.changeStatus(a, sus.id(), Status.SUSPENDED, 1);
        assertThat(svc.expiring(a, (Integer) 0, null, 50).items()).extracting("number").containsExactly("E1");
        assertThat(svc.expiring(a, (Integer) 30, null, 50).items()).extracting("number").containsExactly("E1", "E2");
        var p1 = svc.expiring(a, (Integer) 365, null, 2);
        assertThat(p1.nextCursor()).isNotNull();
        assertThat(svc.expiring(a, (Integer) 365, p1.nextCursor(), 2).items()).extracting("number").containsExactly("E3");
        assertThat(fail(() -> svc.expiring(a, (Integer) (-1), null, 5)).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void versionedStatusAndRenewalWithTerminalRevocation() {
        var a = ctx("ten_c3", "admin");
        var c = svc.register(a, in("s1", "V1", TODAY.plusDays(5)), "v1");
        assertThat(fail(() -> svc.changeStatus(a, c.id(), Status.SUSPENDED, 7)).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        var s = svc.changeStatus(a, c.id(), Status.SUSPENDED, 1);
        assertThat(s.version()).isEqualTo(2);
        var r = svc.renew(a, c.id(), TODAY.plusYears(2), 2);
        assertThat(r.expiresOn()).isEqualTo(TODAY.plusYears(2));
        assertThat(fail(() -> svc.renew(a, c.id(), TODAY.minusYears(9), 3)).kind()).isEqualTo(Kind.INVALID);
        var rv = svc.changeStatus(a, c.id(), Status.REVOKED, 3);
        assertThat(rv.status()).isEqualTo(Status.REVOKED);
        assertThat(fail(() -> svc.changeStatus(a, c.id(), Status.ACTIVE, 4)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.renew(a, c.id(), TODAY.plusYears(3), 4)).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void tenantIsolationAndDatabaseGuards() {
        var a = ctx("ten_c4", "admin");
        var c = svc.register(a, in("s1", "T1", null), "t1");
        assertThat(fail(() -> svc.get(ctx("ten_c6", "admin"), c.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(ctx("ten_c6", "admin"), null, null, null, 50).items()).isEmpty();
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("delete from workforce.staff_credential"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update workforce.staff_credential set number = 'ZZ'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update workforce.staff_credential set status = 'expired'"))).isInstanceOf(Exception.class);
    }

    @Test
    void httpFlagOffIs404AndOnRequiresKeysAndIfMatch() throws Exception {
        TenantContextHolder.set(new TenantContext("ten_c1", Set.of("*"), "u-admin", Set.of("admin"), false));
        mvc.perform(get("/api/v1/workforce/staff-credentials")).andExpect(status().isNotFound());
        TenantContextHolder.set(new TenantContext("ten_c5", Set.of("*"), "u-admin", Set.of("admin"), false));
        String body = "{\"staffId\":\"s1\",\"kind\":\"k\",\"number\":\"H1\",\"issuer\":\"i\",\"issuedOn\":\"2030-01-01\"}";
        mvc.perform(post("/api/v1/workforce/staff-credentials").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        var res = mvc.perform(post("/api/v1/workforce/staff-credentials").contentType(MediaType.APPLICATION_JSON).content(body).header("Idempotency-Key", "h1")).andExpect(status().isCreated()).andReturn();
        String id = new tools.jackson.databind.json.JsonMapper().readTree(res.getResponse().getContentAsString()).get("id").asText();
        mvc.perform(post("/api/v1/workforce/staff-credentials/" + id + "/status").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"suspended\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/workforce/staff-credentials/" + id + "/status").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"suspended\"}").header("If-Match", "\"1\"")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/workforce/staff-credentials/expiring")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/workforce/staff-credentials").contentType(MediaType.APPLICATION_JSON).content("{not json").header("Idempotency-Key", "h2")).andExpect(status().isBadRequest());
        TenantContextHolder.set(new TenantContext("ten_c5", Set.of("*"), "u-clin", Set.of("clinician"), false));   // role before body: 403 on malformed JSON
        mvc.perform(post("/api/v1/workforce/staff-credentials").contentType(MediaType.APPLICATION_JSON).content("{not json").header("Idempotency-Key", "h3")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/workforce/staff-credentials/" + id + "/status").contentType(MediaType.APPLICATION_JSON).content("{not json").header("If-Match", "\"1\"")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/workforce/staff-credentials/" + id + "/renewal").contentType(MediaType.APPLICATION_JSON).content("{not json").header("If-Match", "\"1\"")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/workforce/staff-credentials/expiring?withinDays=abc")).andExpect(status().isBadRequest());
    }
}
