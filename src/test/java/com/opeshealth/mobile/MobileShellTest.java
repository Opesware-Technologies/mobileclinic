package com.opeshealth.mobile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.api.FormRegisterProblemAdvice;
import com.opeshealth.platform.api.MobileAppConfigController;
import com.opeshealth.platform.api.MobileShellController;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.mobileshell.MobileShellService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.mobileshell.JdbcMobileShellRepository;
import com.opeshealth.platform.infrastructure.mobileshell.MobileShellConfig;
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
import java.util.concurrent.CopyOnWriteArrayList;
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

/**
 * Mobile app shell (flag api.mobile_practitioner) on real PostgreSQL as the NOBYPASSRLS app role: versioned policy acceptance (staff and patient, re-prompt on a
 * new version), patient privacy-rights requests (idempotency, one open per type, audit, outbox), facility names, tenant isolation, role-before-validation and the
 * public app-config. Synthetic data only.
 */
class MobileShellTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static JdbcTenantFeatureFlags flags;
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(MobileShellTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ms_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_ms1','S1'),('ten_ms2','S2'),('ten_ms3','S3')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_ms1','api.mobile_practitioner',true),('ten_ms2','api.mobile_practitioner',true)");
            s.execute("INSERT INTO platform.facilities (tenant_id, facility_id, display_name) VALUES ('ten_ms1','f1','Synthetic North Clinic'),('ten_ms1','f2','Alpha Health Centre'),"
                    + "('ten_ms1','f3','Zeta Hospital'),('ten_ms2','f1','Other Tenant Clinic')");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ms_login", "postgres"), "ms_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        flags = new JdbcTenantFeatureFlags(tx, app);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static MobileShellService service(String staffV, String patientV) {
        AuditRecorder audit = (ctx, f, action, id, details) -> AUDIT.add(action + "|" + id + "|" + ctx.actorId());
        return new MobileShellService(tx, new JdbcMobileShellRepository(app), new JdbcIdempotencyKeys(app), MobileShellConfig.outbox(app), audit,
                new MobileShellService.Versions(staffV, patientV, "https://example.invalid/staff", "https://example.invalid/patient"), CLOCK);
    }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static long outbox(String type) { return owner.queryForObject("select count(*) from platform.outbox_events where event_type = ?", Long.class, type); }

    @Test
    void policyAcceptanceIsVersionedPerAudienceAndRepromptsOnANewVersion() {
        var v1 = service("2026-11-01", "p-1");
        var nurse = ctx("ten_ms1", "triage_nurse", "f1");
        var patient = ctx("ten_ms1", "patient", "f1");
        assertThat(v1.policy(nurse).accepted()).isFalse();
        assertThat(v1.policy(nurse).audience()).isEqualTo("staff");
        assertThat(v1.policy(patient).audience()).isEqualTo("patient");
        assertThat(v1.policy(patient).currentVersion()).isEqualTo("p-1");
        assertThat(fail(() -> v1.accept(nurse, "p-1", null))).isEqualTo(Kind.STATE_CONFLICT);   // not the staff version
        assertThat(fail(() -> v1.accept(nurse, null, null))).isEqualTo(Kind.INVALID);
        var a = v1.accept(nurse, "2026-11-01", "1.0.0");
        assertThat(a.created()).isTrue();
        assertThat(a.policy().accepted()).isTrue();
        assertThat(v1.accept(nurse, "2026-11-01", "1.0.0").created()).isFalse();   // naturally idempotent
        assertThat(outbox("platform.policy.accepted")).isEqualTo(1);
        assertThat(AUDIT).anyMatch(x -> x.startsWith("UPDATE_SYSTEM_CONFIG|policy:staff:2026-11-01|u-triage_nurse-ten_ms1"));
        assertThat(v1.policy(ctx("ten_ms1", "clinician", "f1")).accepted()).isFalse();   // another user
        assertThat(v1.policy(ctx("ten_ms2", "triage_nurse", "f1")).accepted()).isFalse();   // same actor id pattern, other tenant
        // the owner publishes a new version: the same user is asked again, the previous acceptance is still reported
        var v2 = service("2026-12-01", "p-1");
        var p = v2.policy(nurse);
        assertThat(p.accepted()).isFalse();
        assertThat(p.acceptedVersion()).isEqualTo("2026-11-01");
        assertThat(v2.accept(nurse, "2026-12-01", null).policy().accepted()).isTrue();
        assertThat(v2.accept(patient, "p-1", null).created()).isTrue();
        assertThat(fail(() -> v1.policy(ctx("ten_ms1", "fhir_partner", "f1")))).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void privacyRequestsArePatientOnlyIdempotentOnePerTypeAndAudited() {
        var s = service("v1", "v1");
        var patient = ctx("ten_ms1", "patient", "f1");
        var r1 = s.request(patient, "export", " please email ", "k-1");
        assertThat(r1.created()).isTrue();
        assertThat(r1.request().status()).isEqualTo("received");
        assertThat(r1.request().note()).isEqualTo("please email");
        assertThat(s.request(patient, "export", "please email", "k-1").request().id()).isEqualTo(r1.request().id());   // replay
        assertThat(fail(() -> s.request(patient, "deletion", null, "k-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        var again = s.request(patient, "export", null, "k-2");
        assertThat(again.created()).isFalse();   // one open request per type
        assertThat(again.request().id()).isEqualTo(r1.request().id());
        var del = s.request(patient, "deletion", null, "k-3");
        assertThat(del.created()).isTrue();
        assertThat(s.requests(patient)).hasSize(2);
        assertThat(fail(() -> s.request(patient, "erase", null, "k-4"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> s.request(patient, "export", null, null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> s.request(patient, "export", "x".repeat(501), "k-5"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> s.request(ctx("ten_ms1", "admin", "*"), "export", null, "k-6"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(s.requests(ctx("ten_ms2", "patient", "f1"))).isEmpty();
        assertThat(AUDIT).anyMatch(x -> x.startsWith("EXPORT_DATA|privacy-request:" + r1.request().id()));
        assertThat(AUDIT).anyMatch(x -> x.startsWith("UPDATE_PATIENT|privacy-request:" + del.request().id()));
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where event_type = ? and aggregate_id in (?, ?)", Long.class, "platform.privacy_request.received", r1.request().id(), del.request().id())).isEqualTo(2);
        assertThat(tx.execute(ctx("ten_ms2", "admin", "*"), () -> app.queryForObject("select count(*) from platform.privacy_request", Long.class))).isZero();
    }

    @Test
    void facilitiesAreTheCallersOwnWithNames() {
        var s = service("v1", "v1");
        assertThat(s.facilities(ctx("ten_ms1", "clinician", "f2", "f1", "f9"))).extracting(f -> f.facilityId() + "=" + f.name())
                .containsExactly("f2=Alpha Health Centre", "f9=f9", "f1=Synthetic North Clinic");
        assertThat(s.facilities(ctx("ten_ms1", "admin", "*"))).hasSize(3);
        assertThat(s.facilities(ctx("ten_ms2", "admin", "*"))).extracting(f -> f.name()).containsExactly("Other Tenant Clinic");
        assertThat(fail(() -> s.facilities(ctx("ten_ms1", "patient", "f1")))).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void httpFlagGateRoleBeforeValidationAndPublicAppConfig() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new MobileShellController(service("v1", "v1"), flags),
                new MobileAppConfigController("1.2.0", "1.3.0", true, "Down for maintenance", "Maintenance en cours", "", ""))
                .setControllerAdvice(new FormRegisterProblemAdvice()).build();
        TenantContextHolder.set(ctx("ten_ms3", "patient", "f1"));
        mvc.perform(get("/api/v1/platform/my-policy-acceptance")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_ms1", "clinician", "f1"));
        mvc.perform(post("/api/v1/platform/my-privacy-requests").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/platform/my-facilities")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].name").value("Synthetic North Clinic"));
        mvc.perform(post("/api/v1/platform/my-policy-acceptance").contentType(MediaType.APPLICATION_JSON).content("{\"version\":\"v1\"}")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.accepted").value(true));
        TenantContextHolder.set(ctx("ten_ms1", "fhir_partner", "f1"));
        mvc.perform(post("/api/v1/platform/my-policy-acceptance").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        TenantContextHolder.set(new TenantContext("ten_ms1", Set.of("f1"), "u-http-patient", Set.of("patient"), false));
        mvc.perform(post("/api/v1/platform/my-privacy-requests").contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"export\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/platform/my-privacy-requests").header("Idempotency-Key", "h-1").contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"deletion\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("received"));
        mvc.perform(get("/api/v1/platform/my-facilities")).andExpect(status().isForbidden());
        TenantContextHolder.clear();
        mvc.perform(get(MobileAppConfigController.PATH)).andExpect(status().isOk()).andExpect(jsonPath("$.minVersion").value("1.2.0"))
                .andExpect(jsonPath("$.maintenance").value(true)).andExpect(jsonPath("$.maintenanceMessage.fr").value("Maintenance en cours"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("max-age=300")));
    }
}
