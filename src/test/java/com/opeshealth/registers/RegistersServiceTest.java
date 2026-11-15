package com.opeshealth.registers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.registers.api.RegisterModuleControllers;
import com.opeshealth.registers.api.RegistersProblemAdvice;
import com.opeshealth.registers.application.RegistersException;
import com.opeshealth.registers.application.RegistersException.Kind;
import com.opeshealth.registers.application.RegistersService;
import com.opeshealth.registers.application.RegistersService.CatalogueInput;
import com.opeshealth.registers.application.RegistersService.RecordChange;
import com.opeshealth.registers.application.RegistersService.RecordInput;
import com.opeshealth.registers.infrastructure.JdbcRegistersRepository;
import com.opeshealth.registers.infrastructure.OutboxRegistersEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

/** Register modules on real PostgreSQL as the NOBYPASSRLS app role (own tenants rg1..rg4, not shared with any e2e class). */
class RegistersServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static RegistersService svc;
    private static MockMvc mvc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(RegistersServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rg_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'rg' || g, 'R' || g FROM generate_series(1, 4) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('rg3','api.health_information_mgmt',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rg_login", "postgres"), "rg_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        svc = new RegistersService(tx, new JdbcRegistersRepository(app), new OutboxRegistersEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new RegisterModuleControllers.HealthInformationMgmt(svc, flags), new RegisterModuleControllers.LongTermCare(svc, flags)).setControllerAdvice(new RegistersProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static RegistersException fail(Runnable r) {
        try { r.run(); } catch (RegistersException e) { return e; }
        throw new AssertionError("expected RegistersException");
    }

    private static RecordInput in(String form, String fac, String title) { return new RecordInput(form, fac, title, "CH-1", Map.of("shelf", "A1")); }

    @Test
    void chartTracerFollowsOnlyTheBlueprintStatesAndPlainRegistersStayRecorded() {
        var a = ctx("rg1", "admin", "f1");
        var r = svc.create(a, "health_information_mgmt", in("record_request_chart_tracer", "f1", "Chart 1"), "k1");
        assertThat(r.status()).isEqualTo("requested");
        assertThat(fail(() -> svc.update(a, "health_information_mgmt", r.id(), new RecordChange(null, null, "tracked_in", 1))).kind()).isEqualTo(Kind.INVALID);   // skipping is refused
        var out = svc.update(a, "health_information_mgmt", r.id(), new RecordChange(null, Map.of("shelf", "B2"), "tracked_out", 1));
        assertThat(out.status()).isEqualTo("tracked_out");
        assertThat(out.version()).isEqualTo(2);
        assertThat(fail(() -> svc.update(a, "health_information_mgmt", r.id(), new RecordChange(null, null, "requested", 2))).kind()).isEqualTo(Kind.INVALID);   // no reversal
        assertThat(fail(() -> svc.update(a, "health_information_mgmt", r.id(), new RecordChange(null, null, null, 1))).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        var plain = svc.create(a, "health_information_mgmt", in("completeness_audit", "f1", "Audit"), "k2");
        assertThat(plain.status()).isEqualTo("recorded");
        assertThat(fail(() -> svc.update(a, "health_information_mgmt", plain.id(), new RecordChange(null, null, "approved", 1))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.create(a, "health_information_mgmt", in("nope", "f1", "x"), "k3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.create(a, "health_information_mgmt", in("completeness_audit", "f1", " "), "k4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.counts(a, "health_information_mgmt")).extracting(c -> c.formKey() + ":" + c.status() + ":" + c.count())
                .containsExactlyInAnyOrder("record_request_chart_tracer:tracked_out:1", "completeness_audit:recorded:1");
    }

    @Test
    void tenantIsolationRolesFacilityScopeIdempotencyAndEvents() {
        var a = ctx("rg1", "admin", "f1");
        var r = svc.create(a, "long_term_care", in("adl_chart", "f1", "ADL"), "same");
        assertThat(svc.create(a, "long_term_care", in("adl_chart", "f1", "ADL"), "same").id()).isEqualTo(r.id());
        assertThat(fail(() -> svc.create(a, "long_term_care", in("adl_chart", "f1", "Other"), "same")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        // RLS read: another tenant sees nothing; RLS write: a forged tenant id cannot be inserted
        var b = ctx("rg2", "admin", "f1");
        assertThat(svc.list(b, "long_term_care", null, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> svc.get(b, "long_term_care", r.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.update(b, "long_term_care", r.id(), new RecordChange("x", null, null, 1))).kind()).isEqualTo(Kind.NOT_FOUND);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> tx.execute(b, () -> app.update(
                "insert into governance.register_record (tenant_id, id, module, form_key, title, status, created_by_actor, created_at, updated_at) values ('rg1','forged','long_term_care','adl_chart','t','recorded','x',now(),now())")))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        // roles are checked first
        assertThat(fail(() -> svc.create(ctx("rg1", "patient", "f1"), "long_term_care", in("adl_chart", "f1", "x"), "k")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.addCatalogue(ctx("rg1", "clinician", "f1"), "long_term_care", new CatalogueInput("k", "c", "l", null), "k")).kind()).isEqualTo(Kind.FORBIDDEN);
        // facility scope
        assertThat(fail(() -> svc.create(ctx("rg1", "admin", "f1"), "long_term_care", in("adl_chart", "f9", "x"), "kf")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        var other = svc.create(ctx("rg1", "admin", "f2"), "long_term_care", in("adl_chart", "f2", "Other facility"), "kg");
        assertThat(fail(() -> svc.get(a, "long_term_care", other.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(a, "long_term_care", null, null, null, 10).items()).extracting("title").containsExactly("ADL");
        // cursor pagination
        for (int i = 0; i < 3; i++) svc.create(a, "long_term_care", in("family_visit_log", "f1", "v" + i), "p" + i);
        var p1 = svc.list(a, "long_term_care", null, null, null, 2);
        assertThat(p1.nextCursor()).isNotNull();
        assertThat(svc.list(a, "long_term_care", null, null, p1.nextCursor(), 10).items()).hasSize(2);
        // catalogue (clinic-configurable, unique per code, nothing seeded)
        assertThat(svc.catalogue(a, "long_term_care", null, null, 10).items()).isEmpty();
        svc.addCatalogue(a, "long_term_care", new CatalogueInput("ward", "W1", "Ward 1", null), "c1");
        assertThat(fail(() -> svc.addCatalogue(a, "long_term_care", new CatalogueInput("ward", "w1", "Dup", null), "c2")).kind()).isEqualTo(Kind.INVALID);
        // outbox events
        Integer ev = tx.execute(a, () -> app.queryForObject("select count(*) from platform.outbox_events where event_type = 'long_term_care.record.created'", Integer.class));
        assertThat(ev).isEqualTo(5);
    }

    @Test
    void httpFlagOffIs404AndFlagOnRoundTrips() throws Exception {
        TenantContextHolder.set(new TenantContext("rg4", Set.of("*"), "u", Set.of("admin"), false));
        mvc.perform(get("/api/v1/health-information-mgmt/records")).andExpect(status().isNotFound());
        TenantContextHolder.set(new TenantContext("rg3", Set.of("*"), "u", Set.of("admin"), false));
        mvc.perform(get("/api/v1/long-term-care/records")).andExpect(status().isNotFound());   // another module's flag is a different switch
        String body = "{\"formKey\":\"record_request_chart_tracer\",\"title\":\"T\",\"data\":{\"a\":1}}";
        mvc.perform(post("/api/v1/health-information-mgmt/records").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());   // Idempotency-Key required
        var res = mvc.perform(post("/api/v1/health-information-mgmt/records").header("Idempotency-Key", "h1").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn();
        String id = tools.jackson.databind.json.JsonMapper.builder().build().readTree(res.getResponse().getContentAsString()).get("id").asString();
        mvc.perform(patch("/api/v1/health-information-mgmt/records/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"tracked_out\"}")).andExpect(status().isBadRequest());   // expectedVersion required
        mvc.perform(patch("/api/v1/health-information-mgmt/records/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"tracked_out\",\"expectedVersion\":1}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/health-information-mgmt/reports/counts")).andExpect(status().isOk());
        TenantContextHolder.set(new TenantContext("rg3", Set.of("*"), "u", Set.of("patient"), false));
        mvc.perform(get("/api/v1/health-information-mgmt/records")).andExpect(status().isForbidden());
    }
}
