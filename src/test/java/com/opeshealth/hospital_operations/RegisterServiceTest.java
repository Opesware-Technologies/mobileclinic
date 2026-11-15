package com.opeshealth.hospital_operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.hospital_operations.api.FacilityPreparednessController;
import com.opeshealth.hospital_operations.api.MedicalEducationController;
import com.opeshealth.hospital_operations.api.MedicalWasteController;
import com.opeshealth.hospital_operations.api.OperationsProblemAdvice;
import com.opeshealth.hospital_operations.api.StaffLearningController;
import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.application.RegisterService;
import com.opeshealth.hospital_operations.application.RegisterService.ItemInput;
import com.opeshealth.hospital_operations.application.RegisterService.RecordEdit;
import com.opeshealth.hospital_operations.application.RegisterService.RecordInput;
import com.opeshealth.hospital_operations.domain.Registers.CatalogueItem;
import com.opeshealth.hospital_operations.domain.Registers.FieldDef;
import com.opeshealth.hospital_operations.infrastructure.JdbcRegisterRepository;
import com.opeshealth.hospital_operations.infrastructure.OutboxOperationsEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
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

/** Operational registers (D600) on real PostgreSQL as the NOBYPASSRLS app role: flow, catalogue, range flag, idempotency, RLS read+write, roles, facility scope, append-only history, HTTP layer. Each test uses its own tenant. */
class RegisterServiceTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate owner;
    private static RegisterService svc;
    private static MockMvc mvc;
    private static final Clock CLOCK = Clock.systemUTC();
    private static final String W = "medical_waste";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(RegisterServiceTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE reg_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_r' || g, 'R' || g FROM generate_series(1, 20) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_r15','api.medical_waste',true),('ten_r15','api.facility_preparedness',true),('ten_r15','api.staff_learning',true),('ten_r15','api.medical_education',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("reg_login", "postgres"), "reg_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        svc = new RegisterService(tx, new JdbcRegisterRepository(app, tools.jackson.databind.json.JsonMapper.builder().build()), new OutboxOperationsEvents(app), new JdbcIdempotencyKeys(app), CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new MedicalWasteController(svc, flags), new FacilityPreparednessController(svc, flags), new StaffLearningController(svc, flags), new MedicalEducationController(svc, flags))
                .setControllerAdvice(new OperationsProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac.length == 0 ? new String[] {"*"} : fac), "u-" + role, Set.of(role), false); }
    private static TenantContext admin(String t) { return ctx(t, "admin"); }
    private static void as(String tenant, String role) { TenantContextHolder.set(ctx(tenant, role)); }

    private static ItemInput item(String code, List<String> flow, List<FieldDef> fields, BigDecimal min, BigDecimal max) { return new ItemInput(code, "Type " + code, null, flow, fields, min, max, null); }
    private static CatalogueItem makeItem(String t, String module, String code, List<String> flow, List<FieldDef> fields, BigDecimal min, BigDecimal max) { return svc.createItem(admin(t), module, item(code, flow, fields, min, max), "i-" + t + code + module); }
    private static RecordInput rec(String kind, String title) { return new RecordInput("f1", kind, title, null, null, null, null, null, null); }

    private static OperationsException fail(Runnable r) {
        try { r.run(); } catch (OperationsException e) { return e; }
        throw new AssertionError("expected OperationsException");
    }

    @Test
    void aWasteRecordWalksTheBlueprintFlowAndKeepsATimedHistory() {
        makeItem("ten_r1", W, "red-bags", null, List.of(new FieldDef("bagCount", "number", true, null)), null, null);
        var r = svc.createRecord(admin("ten_r1"), W, new RecordInput("f1", "red-bags", "Ward 3 sharps", "ward-3", null, new BigDecimal("4.5"), "kg", Map.of("bagCount", 3), null), "k1");
        assertThat(r.status()).isEqualTo("segregated");
        assertThat(r.version()).isEqualTo(1);
        // not allowed: skipping states, going backwards
        assertThat(fail(() -> svc.transition(admin("ten_r1"), W, r.id(), "stored", null)).kind()).isEqualTo(Kind.INVALID);
        for (String next : List.of("collected", "stored", "disposed", "manifest_signed")) svc.transition(admin("ten_r1"), W, r.id(), next, "by hand");
        var done = svc.get(admin("ten_r1"), W, r.id());
        assertThat(done.status()).isEqualTo("manifest_signed");
        assertThat(done.version()).isEqualTo(5);
        assertThat(svc.history(admin("ten_r1"), W, r.id())).extracting(e -> e.toStatus()).containsExactly("segregated", "collected", "stored", "disposed", "manifest_signed");
        assertThat(svc.history(admin("ten_r1"), W, r.id()).get(1).fromStatus()).isEqualTo("segregated");
        assertThat(svc.history(admin("ten_r1"), W, r.id()).get(1).actor()).isEqualTo("u-admin");
        assertThat(fail(() -> svc.transition(admin("ten_r1"), W, r.id(), "disposed", null)).kind()).isEqualTo(Kind.INVALID);
        // closed: no more edits
        var e = fail(() -> svc.updateRecord(admin("ten_r1"), W, r.id(), new RecordEdit("x", null, null, null, null, Map.of("bagCount", 1), done.version())));
        assertThat(e.getMessage()).contains("closed");
        // events carry ids and state names only
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where tenant_id = 'ten_r1' and event_type = 'medical_waste.record.status_changed'", Integer.class)).isEqualTo(4);
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where tenant_id = 'ten_r1' and payload::text like '%Ward 3%'", Integer.class)).isZero();
    }

    @Test
    void aClinicCanRestrictTheFlowAndSkipOptionalMortuaryStyleStatesOnlyWhereTheBlueprintAllows() {
        makeItem("ten_r2", W, "manifest-only", List.of("collected", "disposed"), null, null, null);
        var r = svc.createRecord(admin("ten_r2"), W, rec("manifest-only", "Batch"), "k");
        assertThat(r.status()).isEqualTo("collected");
        assertThat(fail(() -> svc.transition(admin("ten_r2"), W, r.id(), "stored", null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(svc.transition(admin("ten_r2"), W, r.id(), "disposed", null).status()).isEqualTo("disposed");
    }

    @Test
    void theCatalogueIsClinicOwnedUniqueVersionedAndFlowIsFrozenOnceRecordsExist() {
        var a = makeItem("ten_r3", W, "kind-a", null, null, null, null);
        assertThat(svc.items(admin("ten_r3"), W, null, null, 50).items()).hasSize(1);
        assertThat(fail(() -> svc.createItem(admin("ten_r3"), W, item("kind-a", null, null, null, null), "other")).kind()).isEqualTo(Kind.CONFLICT);
        assertThat(fail(() -> svc.createRecord(admin("ten_r3"), W, rec("nope", "x"), "k")).kind()).isEqualTo(Kind.INVALID);
        // update: code immutable, stale version conflicts
        var upd = svc.updateItem(admin("ten_r3"), W, a.id(), new ItemInput(null, "Renamed", null, null, null, null, null, null), 1);
        assertThat(upd.name()).isEqualTo("Renamed");
        assertThat(upd.version()).isEqualTo(2);
        assertThat(fail(() -> svc.updateItem(admin("ten_r3"), W, a.id(), new ItemInput(null, "Again", null, null, null, null, null, null), 1)).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(fail(() -> svc.updateItem(admin("ten_r3"), W, a.id(), new ItemInput("kind-z", null, null, null, null, null, null, null), 2)).kind()).isEqualTo(Kind.INVALID);
        // an inactive type takes no new records
        svc.updateItem(admin("ten_r3"), W, a.id(), new ItemInput(null, null, false, null, null, null, null, null), 2);
        assertThat(fail(() -> svc.createRecord(admin("ten_r3"), W, rec("kind-a", "x"), "k2")).getMessage()).contains("not active");
        svc.updateItem(admin("ten_r3"), W, a.id(), new ItemInput(null, null, true, null, null, null, null, null), 3);
        svc.createRecord(admin("ten_r3"), W, rec("kind-a", "x"), "k3");
        assertThat(fail(() -> svc.updateItem(admin("ten_r3"), W, a.id(), new ItemInput(null, null, null, List.of("collected"), null, null, null, null), 4)).getMessage()).contains("flow cannot change");
        // the same code may exist in another module
        makeItem("ten_r3", "staff_learning", "kind-a", null, null, null, null);
        // the visitor-only flag is refused elsewhere
        assertThat(fail(() -> svc.createItem(admin("ten_r3"), W, new ItemInput("x1", "X", null, null, null, null, null, true), "kx")).getMessage()).contains("visitor_security");
    }

    @Test
    void aQuantityOutsideTheClinicsConfiguredLimitIsFlaggedAndPublishedNothingIsFlaggedWithoutLimits() {
        makeItem("ten_r4", "facility_preparedness", "tank-level", null, null, new BigDecimal("10"), new BigDecimal("20"));
        makeItem("ten_r4", "facility_preparedness", "free-log", null, null, null, null);
        var ok = svc.createRecord(admin("ten_r4"), "facility_preparedness", new RecordInput("f1", "tank-level", "Reading A", null, null, new BigDecimal("15"), "m3", null, null), "a");
        var low = svc.createRecord(admin("ten_r4"), "facility_preparedness", new RecordInput("f1", "tank-level", "Reading B", null, null, new BigDecimal("9.9"), "m3", null, null), "b");
        var free = svc.createRecord(admin("ten_r4"), "facility_preparedness", new RecordInput("f1", "free-log", "Reading C", null, null, new BigDecimal("9999"), "x", null, null), "c");
        assertThat(ok.flagged()).isFalse();
        assertThat(low.flagged()).isTrue();
        assertThat(free.flagged()).isFalse();
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where tenant_id = 'ten_r4' and event_type = 'facility_preparedness.record.out_of_range'", Integer.class)).isEqualTo(1);
        // editing a flagged record back into range clears the flag
        var fixed = svc.updateRecord(admin("ten_r4"), "facility_preparedness", low.id(), new RecordEdit("Reading B", null, null, new BigDecimal("12"), "m3", null, low.version()));
        assertThat(fixed.flagged()).isFalse();
        assertThat(svc.list(admin("ten_r4"), "facility_preparedness", null, null, true, null, null, null, null, 50).items()).isEmpty();
        // a quantity needs its unit (service rule and DB constraint)
        assertThat(fail(() -> svc.createRecord(admin("ten_r4"), "facility_preparedness", new RecordInput("f1", "free-log", "No unit", null, null, BigDecimal.ONE, null, null, null), "d")).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> owner.update("update hospital_operations.register_record set unit = null where tenant_id = 'ten_r4' and id = ?", ok.id())).hasMessageContaining("register_record_quantity_unit");
    }

    @Test
    void idempotentCreatesReplayTheSameRecordAndRefuseADifferentRequest() {
        makeItem("ten_r5", W, "k", null, null, null, null);
        var a = svc.createRecord(admin("ten_r5"), W, rec("k", "Same"), "same-key");
        var b = svc.createRecord(admin("ten_r5"), W, rec("k", "Same"), "same-key");
        assertThat(b.id()).isEqualTo(a.id());
        assertThat(fail(() -> svc.createRecord(admin("ten_r5"), W, rec("k", "Different"), "same-key")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(owner.queryForObject("select count(*) from hospital_operations.register_record where tenant_id = 'ten_r5'", Integer.class)).isEqualTo(1);
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where tenant_id = 'ten_r5' and event_type = 'medical_waste.record.created'", Integer.class)).isEqualTo(1);
    }

    @Test
    void tenantsNeverSeeOrChangeEachOthersRegistersAndHistoryIsAppendOnly() {
        makeItem("ten_r6", W, "k", null, null, null, null);
        var r = svc.createRecord(admin("ten_r6"), W, rec("k", "Mine"), "k");
        // read isolation through the service and through raw SQL as the app role
        assertThat(fail(() -> svc.get(admin("ten_r7"), W, r.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.transition(admin("ten_r7"), W, r.id(), "collected", null)).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(admin("ten_r7"), W, null, null, null, null, null, null, null, 50).items()).isEmpty();
        assertThat(svc.items(admin("ten_r7"), W, null, null, 50).items()).isEmpty();
        assertThat(svc.summary(admin("ten_r7"), W, null, null)).isEmpty();
        // write isolation: a row for another tenant is refused by RLS, and the app role cannot rewrite or delete history
        assertThatThrownBy(() -> new RlsTenantScopedTransactions(new DataSourceTransactionManager(app.getDataSource()), app).execute(admin("ten_r7"), () -> app.update(
                "insert into hospital_operations.register_record_type (tenant_id, id, module, code, name, flow, created_by_actor, created_at, updated_at) values ('ten_r6','x','medical_waste','zz','Z','[\"segregated\"]','u',now(),now())")))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> new RlsTenantScopedTransactions(new DataSourceTransactionManager(app.getDataSource()), app).execute(admin("ten_r6"), () -> app.update("update hospital_operations.register_status_event set actor = 'x'")))
                .rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> new RlsTenantScopedTransactions(new DataSourceTransactionManager(app.getDataSource()), app).execute(admin("ten_r6"), () -> app.update("delete from hospital_operations.register_status_event")))
                .rootCause().hasMessageContaining("permission denied");
    }

    @Test
    void rolesAndFacilityScopeAreEnforced() {
        makeItem("ten_r8", W, "k", null, null, null, null);
        assertThat(fail(() -> svc.createItem(ctx("ten_r8", "clinician"), W, item("c2", null, null, null, null), "x")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.createRecord(ctx("ten_r8", "saas_admin"), W, rec("k", "x"), "y")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.createRecord(ctx("ten_r8", "patient"), W, rec("k", "x"), "y")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.items(ctx("ten_r8", "patient"), W, null, null, 5)).kind()).isEqualTo(Kind.FORBIDDEN);
        var r = svc.createRecord(ctx("ten_r8", "clinician"), W, rec("k", "By clinician"), "z");
        assertThat(svc.get(ctx("ten_r8", "saas_admin"), W, r.id()).id()).isEqualTo(r.id());
        assertThat(fail(() -> svc.transition(ctx("ten_r8", "saas_admin"), W, r.id(), "collected", null)).kind()).isEqualTo(Kind.FORBIDDEN);
        // facility scope: a user of f2 only cannot create in f1, cannot read an f1 record, and does not list it
        var f2 = ctx("ten_r8", "admin", "f2");
        assertThat(fail(() -> svc.createRecord(f2, W, rec("k", "x"), "q")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> svc.get(f2, W, r.id())).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.list(f2, W, null, null, null, null, null, null, null, 50).items()).isEmpty();
    }

    @Test
    void reportsAreCountsSumsAndTheTimesOfEachState() {
        makeItem("ten_r9", W, "bags", null, null, null, null);
        var a = svc.createRecord(admin("ten_r9"), W, new RecordInput("f1", "bags", "A", null, null, new BigDecimal("2.5"), "kg", null, null), "a");
        svc.createRecord(admin("ten_r9"), W, new RecordInput("f1", "bags", "B", null, null, new BigDecimal("1.5"), "kg", null, null), "b");
        svc.createRecord(admin("ten_r9"), W, new RecordInput("f1", "bags", "C", null, null, new BigDecimal("9"), "l", null, null), "c");
        svc.transition(admin("ten_r9"), W, a.id(), "collected", null);
        var rows = svc.summary(admin("ten_r9"), W, null, null);
        assertThat(rows).hasSize(3);
        var seg = rows.stream().filter(x -> x.status().equals("segregated") && "kg".equals(x.unit())).findFirst().orElseThrow();
        assertThat(seg.count()).isEqualTo(1);
        assertThat(seg.totalQuantity()).isEqualByComparingTo("1.5");
        var col = rows.stream().filter(x -> x.status().equals("collected")).findFirst().orElseThrow();
        assertThat(col.totalQuantity()).isEqualByComparingTo("2.5");
        // period filter: nothing before the year 2000
        assertThat(svc.summary(admin("ten_r9"), W, null, Instant.parse("2000-01-01T00:00:00Z"))).isEmpty();
        var times = svc.statusTimes(admin("ten_r9"), W, null, null, null, 50);
        assertThat(times.items()).hasSize(3);
        var ta = times.items().stream().filter(x -> x.record().id().equals(a.id())).findFirst().orElseThrow();
        assertThat(ta.history()).extracting(e -> e.toStatus()).containsExactly("segregated", "collected");
        assertThat(ta.history().get(1).at()).isAfterOrEqualTo(ta.history().get(0).at());
    }

    @Test
    void listsPageByCursorWithoutRepeatsAndFilterByKindAndStatus() {
        makeItem("ten_r10", W, "k", null, null, null, null);
        makeItem("ten_r10", W, "other", null, null, null, null);
        for (int i = 0; i < 5; i++) svc.createRecord(admin("ten_r10"), W, new RecordInput("f1", i == 4 ? "other" : "k", "R" + i, null, Instant.parse("2030-01-01T00:00:00Z").plusSeconds(i), null, null, null, null), "p" + i);
        var p1 = svc.list(admin("ten_r10"), W, null, null, null, null, null, null, null, 2);
        var p2 = svc.list(admin("ten_r10"), W, null, null, null, null, null, null, p1.nextCursor(), 2);
        var p3 = svc.list(admin("ten_r10"), W, null, null, null, null, null, null, p2.nextCursor(), 2);
        assertThat(p1.items()).hasSize(2);
        assertThat(p3.items()).hasSize(1);
        assertThat(p3.nextCursor()).isNull();
        assertThat(java.util.stream.Stream.of(p1, p2, p3).flatMap(p -> p.items().stream()).map(x -> x.title())).containsExactly("R4", "R3", "R2", "R1", "R0");
        assertThat(svc.list(admin("ten_r10"), W, "other", null, null, null, null, null, null, 50).items()).hasSize(1);
        assertThat(svc.list(admin("ten_r10"), W, null, "collected", null, null, null, null, null, 50).items()).isEmpty();
        assertThat(fail(() -> svc.list(admin("ten_r10"), W, null, "bogus", null, null, null, null, null, 50)).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.list(admin("ten_r10"), W, null, null, null, null, null, null, "!!!", 50)).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void theHrModulesUseTheirOwnVocabularies() {
        makeItem("ten_r11", "staff_learning", "fire-safety", null, null, null, null);
        makeItem("ten_r11", "medical_education", "rotation", null, null, null, null);
        var c = svc.createRecord(admin("ten_r11"), "staff_learning", new RecordInput(null, "fire-safety", "Course for staff 7", "staff-7", null, null, null, null, null), "c");
        assertThat(c.status()).isEqualTo("course_assigned");
        svc.transition(admin("ten_r11"), "staff_learning", c.id(), "completed", null);
        assertThat(fail(() -> svc.transition(admin("ten_r11"), "staff_learning", c.id(), "cosigned", null)).kind()).isEqualTo(Kind.INVALID);
        var r = svc.createRecord(admin("ten_r11"), "medical_education", rec("rotation", "Rotation"), "r");
        assertThat(r.status()).isEqualTo("rotation_scheduled");
        // a record of one module is not reachable through another module's URL
        assertThat(fail(() -> svc.get(admin("ten_r11"), "staff_learning", r.id())).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    // ---- HTTP -------------------------------------------------------------------------------------------------------------
    @Test
    void httpLayerFlagOffIs404RoleIsCheckedBeforeTheBodyAndIdempotencyKeyIsRequired() throws Exception {
        String base = "/api/v1/medical-waste";
        as("ten_r16", "admin");   // flag OFF (default)
        mvc.perform(get(base + "/records")).andExpect(status().isNotFound());
        mvc.perform(post(base + "/catalogue").contentType(MediaType.APPLICATION_JSON).content("{}").header("Idempotency-Key", "k")).andExpect(status().isNotFound());

        as("ten_r15", "admin");
        mvc.perform(post(base + "/catalogue").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"sharps\",\"name\":\"Sharps\"}")).andExpect(status().isBadRequest());   // no Idempotency-Key
        var made = mvc.perform(post(base + "/catalogue").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "h1")
                .content("{\"code\":\"sharps\",\"name\":\"Sharps\",\"fields\":[{\"name\":\"bags\",\"type\":\"number\",\"required\":true}]}")).andExpect(status().isCreated()).andExpect(jsonPath("$.flow.length()").value(5)).andReturn();
        String body = made.getResponse().getContentAsString();
        assertThat(body).contains("\"version\":1");
        // a refused role gets 403 even with an invalid body
        as("ten_r15", "saas_admin");
        mvc.perform(post(base + "/records").contentType(MediaType.APPLICATION_JSON).content("{\"kind\":\"\"}").header("Idempotency-Key", "x")).andExpect(status().isForbidden());
        mvc.perform(put(base + "/catalogue/anything").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(get(base + "/catalogue")).andExpect(status().isOk());
        as("ten_r15", "clinician");
        mvc.perform(post(base + "/catalogue").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"x2\",\"name\":\"X\"}").header("Idempotency-Key", "x")).andExpect(status().isForbidden());
        // create, bad payload, move, history
        var created = mvc.perform(post(base + "/records").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "h2").content("{\"kind\":\"sharps\",\"title\":\"Bin 1\",\"payload\":{\"bags\":2},\"quantity\":3.2,\"unit\":\"kg\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("segregated")).andReturn().getResponse().getContentAsString();
        String id = tools.jackson.databind.json.JsonMapper.builder().build().readTree(created).get("id").asString();
        mvc.perform(post(base + "/records").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "h3").content("{\"kind\":\"sharps\",\"title\":\"Bin 2\",\"payload\":{\"bags\":\"two\"}}")).andExpect(status().isBadRequest());
        mvc.perform(post(base + "/records/" + id + "/transitions").contentType(MediaType.APPLICATION_JSON).content("{\"to\":\"disposed\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(base + "/records/" + id + "/transitions").contentType(MediaType.APPLICATION_JSON).content("{\"to\":\"collected\",\"note\":\"driver 4\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("collected"));
        mvc.perform(get(base + "/records/" + id + "/history")).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2));
        mvc.perform(get(base + "/reports/summary")).andExpect(status().isOk()).andExpect(jsonPath("$.groups[0].totalQuantity").value(3.2));
        mvc.perform(put(base + "/records/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Bin 1b\",\"payload\":{\"bags\":2},\"version\":1}")).andExpect(status().isConflict());
        mvc.perform(get(base + "/records/nope")).andExpect(status().isNotFound());
        // the other modules answer under their own flag and URL
        mvc.perform(get("/api/v1/staff-learning/records")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/facility-preparedness/records")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/medical-education/records")).andExpect(status().isOk());
        as("ten_r17", "admin");
        mvc.perform(get("/api/v1/staff-learning/records")).andExpect(status().isNotFound());
    }
}
