package com.opeshealth.modules_c;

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
import com.opeshealth.modules_c.api.ModulesCControllers;
import com.opeshealth.modules_c.api.ModulesCProblemAdvice;
import com.opeshealth.modules_c.application.ModulesCException;
import com.opeshealth.modules_c.application.ModulesCException.Kind;
import com.opeshealth.modules_c.application.ModulesCService;
import com.opeshealth.modules_c.application.ModulesCService.CatalogueInput;
import com.opeshealth.modules_c.application.ModulesCService.RecordChange;
import com.opeshealth.modules_c.application.ModulesCService.RecordInput;
import com.opeshealth.modules_c.domain.ModulesC.ModuleRecord;
import com.opeshealth.modules_c.infrastructure.JdbcModulesCRepository;
import com.opeshealth.modules_c.infrastructure.OutboxModulesCEvents;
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
class ModulesCServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static ModulesCService svc;
    private static MockMvc mvc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ModulesCServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rg_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'rg' || g, 'R' || g FROM generate_series(1, 6) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('rg3','api.housekeeping',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rg_login", "postgres"), "rg_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        svc = new ModulesCService(tx, new JdbcModulesCRepository(app), new OutboxModulesCEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new ModulesCControllers.Housekeeping(svc, flags), new ModulesCControllers.Cssd(svc, flags)).setControllerAdvice(new ModulesCProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static ModulesCException fail(Runnable r) {
        try { r.run(); } catch (ModulesCException e) { return e; }
        throw new AssertionError("expected ModulesCException");
    }

    private static RecordInput in(String form, String fac, String title) { return new RecordInput(form, fac, title, "CH-1", Map.of("shelf", "A1")); }

    @Test
    void cleaningRequestFollowsOnlyTheBlueprintStatesAndPlainModulesCStayRecorded() {
        var a = ctx("rg1", "admin", "f1");
        var r = svc.create(a, "housekeeping", in("cleaning_request", "f1", "Request 1"), "k1");
        assertThat(r.status()).isEqualTo("requested");
        assertThat(fail(() -> svc.update(a, "housekeeping", r.id(), new RecordChange(null, null, "cleaned", 1))).kind()).isEqualTo(Kind.INVALID);   // skipping is refused
        var out = svc.update(a, "housekeeping", r.id(), new RecordChange(null, Map.of("shelf", "B2"), "assigned", 1));
        assertThat(out.status()).isEqualTo("assigned");
        assertThat(out.version()).isEqualTo(2);
        assertThat(fail(() -> svc.update(a, "housekeeping", r.id(), new RecordChange(null, null, "requested", 2))).kind()).isEqualTo(Kind.INVALID);   // no reversal
        assertThat(fail(() -> svc.update(a, "housekeeping", r.id(), new RecordChange(null, null, null, 1))).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        var plain = svc.create(a, "housekeeping", in("terminal_cleaning_signoff", "f1", "Audit"), "k2");
        assertThat(plain.status()).isEqualTo("recorded");
        assertThat(fail(() -> svc.update(a, "housekeeping", plain.id(), new RecordChange(null, null, "approved", 1))).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.create(a, "housekeeping", in("nope", "f1", "x"), "k3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.create(a, "housekeeping", in("terminal_cleaning_signoff", "f1", " "), "k4")).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.counts(a, "housekeeping")).extracting(c -> c.formKey() + ":" + c.status() + ":" + c.count())
                .containsExactlyInAnyOrder("cleaning_request:assigned:1", "terminal_cleaning_signoff:recorded:1");
    }

    @Test
    void tenantIsolationRolesFacilityScopeIdempotencyAndEvents() {
        var a = ctx("rg1", "admin", "f1");
        var r = svc.create(a, "cssd", in("sterilisation_cycle_log", "f1", "ADL"), "same");
        assertThat(svc.create(a, "cssd", in("sterilisation_cycle_log", "f1", "ADL"), "same").id()).isEqualTo(r.id());
        assertThat(fail(() -> svc.create(a, "cssd", in("sterilisation_cycle_log", "f1", "Other"), "same")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        // RLS read: another tenant sees nothing; RLS write: a forged tenant id cannot be inserted
        var b = ctx("rg2", "admin", "f1");
        assertThat(svc.list(b, "cssd", null, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> svc.get(b, "cssd", r.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.update(b, "cssd", r.id(), new RecordChange("x", null, null, 1))).kind()).isEqualTo(Kind.NOT_FOUND);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> tx.execute(b, () -> app.update(
                "insert into governance.modc_record (tenant_id, id, module, form_key, title, status, created_by_actor, created_at, updated_at) values ('rg1','forged','cssd','adl_chart','t','recorded','x',now(),now())")))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        // roles are checked first
        assertThat(fail(() -> svc.create(ctx("rg1", "patient", "f1"), "cssd", in("sterilisation_cycle_log", "f1", "x"), "k")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.addCatalogue(ctx("rg1", "clinician", "f1"), "cssd", new CatalogueInput("k", "c", "l", null), "k")).kind()).isEqualTo(Kind.FORBIDDEN);
        // facility scope
        assertThat(fail(() -> svc.create(ctx("rg1", "admin", "f1"), "cssd", in("sterilisation_cycle_log", "f9", "x"), "kf")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        var other = svc.create(ctx("rg1", "admin", "f2"), "cssd", in("sterilisation_cycle_log", "f2", "Other facility"), "kg");
        assertThat(fail(() -> svc.get(a, "cssd", other.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(a, "cssd", null, null, null, 10).items()).extracting("title").containsExactly("ADL");
        // cursor pagination
        for (int i = 0; i < 3; i++) svc.create(a, "cssd", in("tray_count_defect_tag", "f1", "v" + i), "p" + i);
        var p1 = svc.list(a, "cssd", null, null, null, 2);
        assertThat(p1.nextCursor()).isNotNull();
        assertThat(svc.list(a, "cssd", null, null, p1.nextCursor(), 10).items()).hasSize(2);
        // catalogue (clinic-configurable, unique per code, nothing seeded)
        assertThat(svc.catalogue(a, "cssd", null, null, 10).items()).isEmpty();
        svc.addCatalogue(a, "cssd", new CatalogueInput("ward", "W1", "Ward 1", null), "c1");
        assertThat(fail(() -> svc.addCatalogue(a, "cssd", new CatalogueInput("ward", "w1", "Dup", null), "c2")).kind()).isEqualTo(Kind.INVALID);
        // outbox events
        Integer ev = tx.execute(a, () -> app.queryForObject("select count(*) from platform.outbox_events where event_type = 'cssd.record.created'", Integer.class));
        assertThat(ev).isEqualTo(5);
    }

    @Test
    void httpFlagOffIs404AndFlagOnRoundTrips() throws Exception {
        TenantContextHolder.set(new TenantContext("rg4", Set.of("*"), "u", Set.of("admin"), false));
        mvc.perform(get("/api/v1/housekeeping/records")).andExpect(status().isNotFound());
        TenantContextHolder.set(new TenantContext("rg3", Set.of("*"), "u", Set.of("admin"), false));
        mvc.perform(get("/api/v1/cssd/records")).andExpect(status().isNotFound());   // another module's flag is a different switch
        String body = "{\"formKey\":\"cleaning_request\",\"title\":\"T\",\"data\":{\"a\":1}}";
        mvc.perform(post("/api/v1/housekeeping/records").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());   // Idempotency-Key required
        var res = mvc.perform(post("/api/v1/housekeeping/records").header("Idempotency-Key", "h1").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn();
        String id = tools.jackson.databind.json.JsonMapper.builder().build().readTree(res.getResponse().getContentAsString()).get("id").asString();
        mvc.perform(patch("/api/v1/housekeeping/records/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"assigned\"}")).andExpect(status().isBadRequest());   // expectedVersion required
        mvc.perform(patch("/api/v1/housekeeping/records/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"assigned\",\"expectedVersion\":1}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/housekeeping/reports/counts")).andExpect(status().isOk());
        TenantContextHolder.set(new TenantContext("rg3", Set.of("*"), "u", Set.of("patient"), false));
        mvc.perform(get("/api/v1/housekeeping/records")).andExpect(status().isForbidden());
    }

    /** Nurse audit: the triage nurse keeps the vaccine fridge temperature log (list, read, create) and nothing else of the cold-chain register or of another module. */
    @Test
    void aTriageNurseKeepsTheFridgeLogOnlyOnTheColdChainRegister() {
        String m = "immunisation_cold_chain";
        var admin = ctx("rg5", "admin", "f1");
        var nurse = ctx("rg5", "triage_nurse", "f1");
        var vaccination = svc.create(admin, m, in("vaccination_register", "f1", "Synthetic dose"), "a1");
        var reading = svc.create(nurse, m, new RecordInput("fridge_temperature_log", "f1", "Fridge A", null, Map.of("fridge", "Fridge A", "tempC", 5.2)), "n1");
        assertThat(reading.createdBy()).isEqualTo("u-triage_nurse");
        assertThat(svc.create(nurse, m, new RecordInput("fridge_temperature_log", "f1", "Fridge A", null, Map.of("fridge", "Fridge A", "tempC", 5.2)), "n1").id()).isEqualTo(reading.id());   // retry, no second reading
        assertThat(svc.get(nurse, m, reading.id()).formKey()).isEqualTo("fridge_temperature_log");
        assertThat(svc.list(nurse, m, null, null, null, 50).items()).extracting(ModuleRecord::id).containsExactly(reading.id());      // the other forms are not listed for the nurse
        assertThat(svc.list(admin, m, null, null, null, 50).items()).hasSize(2);
        assertThat(fail(() -> svc.list(nurse, m, "vaccination_register", null, null, 50)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.get(nurse, m, vaccination.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.create(nurse, m, in("vaccination_register", "f1", "x"), "n2")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.create(nurse, m, in("no_such_form", "f1", "x"), "n3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.update(nurse, m, reading.id(), new RecordChange("Fridge B", null, null, reading.version()))).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.counts(nurse, m)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.catalogue(nurse, m, null, null, 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        // another module and another desk role stay closed
        assertThat(fail(() -> svc.list(nurse, "cssd", null, null, null, 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.create(nurse, "housekeeping", in("cleaning_request", "f1", "x"), "n4")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.list(ctx("rg5", "cashier", "f1"), m, null, null, null, 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.list(nurse, "inventory_procurement", null, null, null, 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(ModulesCService.READ_ROLES).doesNotContain("triage_nurse");
        assertThat(ModulesCService.WRITE_ROLES).doesNotContain("triage_nurse");
    }

    /** Pharmacy audit: the pharmacist keeps the pharmacy fridge log (cold chain, that form only) and works the procurement register (reads every form, raises requisitions only). */
    @Test
    void aPharmacistKeepsTheFridgeLogAndRaisesPurchaseRequests() {
        String cc = "immunisation_cold_chain", pr = "inventory_procurement";
        var admin = ctx("rg6", "admin", "f1");
        var ph = ctx("rg6", "pharmacist", "f1");
        var vaccination = svc.create(admin, cc, in("vaccination_register", "f1", "Synthetic dose"), "pa1");
        var reading = svc.create(ph, cc, new RecordInput("fridge_temperature_log", "f1", "Pharmacy fridge", null, Map.of("tempC", 4.8)), "p1");
        assertThat(svc.list(ph, cc, null, null, null, 50).items()).extracting(ModuleRecord::id).containsExactly(reading.id());
        assertThat(fail(() -> svc.get(ph, cc, vaccination.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.create(ph, cc, in("vaccination_register", "f1", "x"), "p2")).kind()).isEqualTo(Kind.FORBIDDEN);
        // procurement: a purchase request (requisition) yes; a purchase order, a supplier or an edit no; every form readable
        var po = svc.create(admin, pr, in("purchase_order", "f1", "PO 1"), "pa2");
        var req = svc.create(ph, pr, in("requisition", "f1", "Amoxicillin 500 mg x 200"), "p3");
        assertThat(req.status()).isEqualTo("requested");
        assertThat(svc.list(ph, pr, null, null, null, 50).items()).extracting(ModuleRecord::id).containsExactlyInAnyOrder(req.id(), po.id());
        assertThat(svc.get(ph, pr, po.id()).formKey()).isEqualTo("purchase_order");
        assertThat(fail(() -> svc.create(ph, pr, in("purchase_order", "f1", "x"), "p4")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.create(ph, pr, in("supplier_record", "f1", "x"), "p5")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.update(ph, pr, req.id(), new RecordChange(null, null, "approved", req.version()))).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.counts(ph, pr)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.list(ph, "housekeeping", null, null, null, 10)).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.create(ctx("rg6", "cashier", "f1"), pr, in("requisition", "f1", "x"), "p6")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(ModulesCService.READ_ROLES).doesNotContain("pharmacist");
        assertThat(ModulesCService.WRITE_ROLES).doesNotContain("pharmacist");
    }
}
