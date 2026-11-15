package com.opeshealth.specialties.forms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.specialties.api.SpecialtiesProblemAdvice;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService.FormInput;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService.Revision;
import com.opeshealth.specialties.application.forms.SpecialtyModule;
import com.opeshealth.specialties.infrastructure.OutboxSpecialtiesEvents;
import com.opeshealth.specialties.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.specialties.infrastructure.forms.JdbcSpecialtyFormsRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Shared checks of a Pass 11a specialty module on real PostgreSQL as a NOBYPASSRLS login of opes_app: RLS read AND write isolation,
 * facility scope, idempotent create, optimistic revision, role refusal before validation, shape validation, reports, flag-off 404 over HTTP.
 * Each subclass runs in its own embedded database with its own tenants.
 */
abstract class SpecialtyFormsTestBase {
    protected static EmbeddedPostgres pg;
    protected static JdbcTemplate app;
    protected static RlsTenantScopedTransactions tx;
    protected static PatientService patients;
    protected static JdbcTenantFeatureFlags flags;
    protected static JdbcIdempotencyKeys idem;
    protected static final JsonMapper JSON = JsonMapper.builder().build();
    protected static final Clock CLOCK = Clock.systemUTC();

    protected SpecialtyFormsService svc;
    protected MockMvc mvc;

    /** The module under test. */
    protected abstract SpecialtyModule module();
    /** Its controller over {@code svc}. */
    protected abstract Object controller(SpecialtyFormsService svc, JdbcTenantFeatureFlags flags);
    protected SpecialtyFormsService build() {
        return new SpecialtyFormsService(module(), tx, new JdbcSpecialtyFormsRepository(app), new PatientAccessPatientDirectory(patients), new OutboxSpecialtiesEvents(app), idem, CLOCK);
    }

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(SpecialtyFormsTestBase.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sf_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_sf' || g, 'SF' || g FROM generate_series(1, 12) g");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sf_login", "postgres"), "sf_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        idem = new JdbcIdempotencyKeys(app);
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @org.junit.jupiter.api.BeforeEach
    void wire() throws Exception {
        svc = build();
        mvc = MockMvcBuilders.standaloneSetup(controller(svc, flags)).setControllerAdvice(new SpecialtiesProblemAdvice()).build();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_sf9','" + module().flag() + "',true) ON CONFLICT DO NOTHING");
        }
    }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    protected static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    protected static Patient patient(String tenant, String facility) {
        return patients.register(ctx(tenant, "admin", facility), facility, new Patient(null, null, null, null, "Synthetic Patient", 40, Patient.Gender.MALE, "+237600000011", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    protected String patientType() { return module().formTypes().stream().filter(t -> !module().facilityLevelTypes().contains(t)).sorted().findFirst().orElseThrow(); }

    protected static JsonNode obj(String json) { return JSON.readTree(json); }

    protected static Kind kind(ThrowingCallable c) {
        try { c.call(); } catch (SpecialtiesException e) { return e.kind(); } catch (Throwable t) { throw new AssertionError("unexpected " + t, t); }
        throw new AssertionError("no exception");
    }

    protected int count(TenantContext c, String sql) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class)); }

    @Test
    void createIsIdempotentShapeValidatedAndEmitsAnIdsOnlyEvent() {
        var c = ctx("ten_sf1", "clinician", "f1");
        var p = patient("ten_sf1", "f1");
        var in = new FormInput(p.id(), null, patientType(), " synthetic note ", obj("{\"field\":\"synthetic-value-77\"}"), null);
        var a = svc.create(c, in, "k1");
        assertThat(a.notes()).isEqualTo("synthetic note");
        assertThat(a.facilityId()).isEqualTo("f1");
        assertThat(a.version()).isEqualTo(1);
        assertThat(svc.create(c, in, "k1").id()).isEqualTo(a.id());                                   // replay
        assertThat(count(c, "select count(*) from " + module().table())).isEqualTo(1);
        assertThat(count(c, "select count(*) from platform.outbox_events where event_type = '" + module().event("created") + "'")).isEqualTo(1);
        String payload = tx.execute(c, () -> app.queryForObject("select payload::text from platform.outbox_events where event_type = ?", String.class, module().event("created")));
        assertThat(payload).contains(a.id()).doesNotContain("synthetic-value-77").doesNotContain("synthetic note");
        assertThat(kind(() -> svc.create(c, new FormInput(p.id(), null, patientType(), "other", null, null), "k1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(kind(() -> svc.create(c, in, null))).isEqualTo(Kind.INVALID);                          // key required
        assertThat(kind(() -> svc.create(c, new FormInput(p.id(), null, "not_a_blueprint_form", null, null, null), "k2"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(c, new FormInput(p.id(), null, patientType(), null, obj("[1,2]"), null), "k3"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(c, new FormInput(p.id(), null, patientType(), null, obj("{\"big\":\"" + "x".repeat(70_000) + "\"}"), null), "k4"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(c, new FormInput("ghost", null, patientType(), null, null, null), "k5"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(kind(() -> svc.create(c, new FormInput(null, null, patientType(), null, null, null), "k6"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(c, new FormInput(p.id(), null, patientType(), null, null, "some-regimen"), "k7"))).isEqualTo(Kind.INVALID);  // no catalogue entry
    }

    @Test
    void rolesAreCheckedBeforeTheBody() {
        var p = patient("ten_sf2", "f1");
        for (String role : List.of("admin", "saas_admin", "receptionist")) {
            var c = ctx("ten_sf2", role, "f1");
            assertThat(kind(() -> svc.create(c, null, null))).as(role).isEqualTo(Kind.FORBIDDEN);
            assertThat(kind(() -> svc.create(c, new FormInput(p.id(), null, patientType(), null, null, null), "r-" + role))).isEqualTo(Kind.FORBIDDEN);
            assertThat(kind(() -> svc.update(c, "x", null, null))).isEqualTo(Kind.FORBIDDEN);
        }
        assertThat(kind(() -> svc.list(ctx("ten_sf2", "saas_admin", "*"), null, null, null, 10))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> svc.activity(ctx("ten_sf2", "receptionist", "*"), (String) null, null))).isEqualTo(Kind.FORBIDDEN);
        var r = svc.create(ctx("ten_sf2", "clinician", "f1"), new FormInput(p.id(), null, patientType(), null, null, null), "ok");
        assertThat(svc.get(ctx("ten_sf2", "admin", "f1"), r.id()).id()).isEqualTo(r.id());              // admin reads
        assertThat(kind(() -> svc.get(ctx("ten_sf2", "saas_admin", "*"), r.id()))).isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void revisionUsesTheVersionAndNeverChangesTheFormOrPatient() {
        var c = ctx("ten_sf3", "clinician", "f1");
        var p = patient("ten_sf3", "f1");
        var r = svc.create(c, new FormInput(p.id(), null, patientType(), "first", obj("{\"a\":1}"), null), "k");
        var r2 = svc.update(c, r.id(), 1L, new Revision("second", obj("{\"a\":2}"), null));
        assertThat(r2.version()).isEqualTo(2);
        assertThat(r2.formType()).isEqualTo(r.formType());
        assertThat(r2.patientId()).isEqualTo(p.id());
        assertThat(svc.get(c, r.id()).answersJson()).contains("2");
        assertThat(kind(() -> svc.update(c, r.id(), 1L, new Revision("stale", null, null)))).isEqualTo(Kind.PRECONDITION_FAILED);
        assertThat(kind(() -> svc.update(c, r.id(), null, new Revision("x", null, null)))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.update(c, "missing", 1L, new Revision("x", null, null)))).isEqualTo(Kind.NOT_FOUND);
        assertThat(kind(() -> svc.update(c, r.id(), 2L, new Revision("x", obj("\"s\""), null)))).isEqualTo(Kind.INVALID);
        assertThat(count(c, "select count(*) from platform.outbox_events where event_type = '" + module().event("updated") + "'")).isEqualTo(1);
    }

    @Test
    void tenantRlsReadAndWriteIsolationFacilityScopeAndNoDelete() {
        var c = ctx("ten_sf4", "clinician", "f1");
        var p = patient("ten_sf4", "f1");
        var r = svc.create(c, new FormInput(p.id(), null, patientType(), null, null, null), "k");
        var other = ctx("ten_sf5", "clinician", "*");
        assertThat(svc.list(other, null, null, null, 50).items()).isEmpty();
        assertThat(kind(() -> svc.get(other, r.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(kind(() -> svc.update(other, r.id(), 1L, new Revision("hijack", null, null)))).isEqualTo(Kind.NOT_FOUND);
        // raw SQL as the app role: a cross-tenant insert is refused, a cross-tenant update touches nothing
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into " + module().table() + " (tenant_id, id, patient_id, form_type, recorded_by_actor, recorded_at, updated_by_actor, updated_at) values ('ten_sf4','x','p',?, 'a', now(), 'a', now())", patientType()))).isInstanceOf(Exception.class);
        assertThat(tx.execute(other, () -> app.update("update " + module().table() + " set notes = 'hijack'"))).isZero();
        assertThat(svc.get(c, r.id()).notes()).isNull();
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from " + module().table()))).isInstanceOf(Exception.class);
        // facility scope
        var f2 = ctx("ten_sf4", "clinician", "f2");
        assertThat(svc.list(f2, null, null, null, 50).items()).isEmpty();
        assertThat(kind(() -> svc.get(f2, r.id()))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(kind(() -> svc.update(f2, r.id(), 1L, new Revision("x", null, null)))).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }

    @Test
    void listPagesFiltersAndActivityCounts() {
        var c = ctx("ten_sf6", "clinician", "f1");
        var p1 = patient("ten_sf6", "f1");
        var p2 = patient("ten_sf6", "f1");
        for (int i = 0; i < 3; i++) svc.create(c, new FormInput(p1.id(), null, patientType(), null, null, null), "a" + i);
        svc.create(c, new FormInput(p2.id(), null, patientType(), null, null, null), "b");
        var page = svc.list(c, null, null, null, 3);
        assertThat(page.items()).hasSize(3);
        assertThat(page.nextCursor()).isNotNull();
        assertThat(svc.list(c, null, null, page.nextCursor(), 3).items()).hasSize(1);
        assertThat(svc.list(c, p2.id(), null, null, 10).items()).hasSize(1);
        assertThat(svc.list(c, null, patientType(), null, 10).items()).hasSize(4);
        assertThat(kind(() -> svc.list(c, null, "bogus", null, 10))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.list(c, null, null, "%%%", 10))).isEqualTo(Kind.INVALID);
        Instant now = Instant.now();
        var act = svc.activity(c, now.minus(1, ChronoUnit.DAYS), now.plus(1, ChronoUnit.DAYS));
        assertThat(act.distinctPatients()).isEqualTo(2);
        assertThat(act.byFormType()).singleElement().satisfies(t -> assertThat(t.count()).isEqualTo(4));
        assertThat(svc.activity(ctx("ten_sf6", "admin", "f2"), now.minus(1, ChronoUnit.DAYS), now.plus(1, ChronoUnit.DAYS)).distinctPatients()).isZero();
        assertThat(kind(() -> svc.activity(c, now, now))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.activity(c, now.minus(400, ChronoUnit.DAYS), now))).isEqualTo(Kind.INVALID);
    }

    @Test
    void httpFlagOffIs404AndTheRoutesBind() throws Exception {
        String base = "/api/v1/specialties/" + module().key();
        TenantContextHolder.set(ctx("ten_sf7", "clinician", "*"));                                           // flag OFF for ten_sf7
        mvc.perform(get(base + "/records")).andExpect(status().isNotFound());
        mvc.perform(post(base + "/records").contentType(MediaType.APPLICATION_JSON).content("{}").header("Idempotency-Key", "z")).andExpect(status().isNotFound());
        var p = patient("ten_sf9", "f1");
        TenantContextHolder.set(ctx("ten_sf9", "clinician", "*"));
        String body = "{\"patientId\":\"" + p.id() + "\",\"formType\":\"" + patientType() + "\",\"answers\":{\"q\":\"v\"}}";
        mvc.perform(post(base + "/records").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());   // no key
        JsonNode created = JSON.readTree(mvc.perform(post(base + "/records").contentType(MediaType.APPLICATION_JSON).content(body).header("Idempotency-Key", "h1"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(created.get("answers").get("q").asString()).isEqualTo("v");
        String id = created.get("id").asString();
        mvc.perform(get(base + "/records/" + id)).andExpect(status().isOk());
        mvc.perform(put(base + "/records/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"notes\":\"n\"}")).andExpect(status().isBadRequest());     // no If-Match
        mvc.perform(put(base + "/records/" + id).header("If-Match", "\"9\"").contentType(MediaType.APPLICATION_JSON).content("{\"notes\":\"n\"}")).andExpect(status().isPreconditionFailed());
        mvc.perform(put(base + "/records/" + id).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON).content("{\"notes\":\"n\"}")).andExpect(status().isOk());
        mvc.perform(get(base + "/reports/activity").param("from", "2020-01-01").param("to", "2020-02-01")).andExpect(status().isOk());
        mvc.perform(get(base + "/reports/activity")).andExpect(status().isBadRequest());
        TenantContextHolder.set(ctx("ten_sf9", "admin", "*"));
        mvc.perform(post(base + "/records").contentType(MediaType.APPLICATION_JSON).content(body).header("Idempotency-Key", "h2")).andExpect(status().isForbidden());
    }
}
