package com.opeshealth.specialties.clinicforms;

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
import com.opeshealth.specialties.api.clinicforms.ClinicFormsController;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService;
import com.opeshealth.specialties.application.clinicforms.ClinicFormService.Input;
import com.opeshealth.specialties.application.clinicforms.ClinicFormSpec;
import com.opeshealth.specialties.infrastructure.OutboxSpecialtiesEvents;
import com.opeshealth.specialties.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.specialties.infrastructure.clinicforms.JdbcClinicFormRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Shared checks for every Pass 11a clinic-forms module on embedded PostgreSQL as a NOBYPASSRLS login of opes_app (D536): RLS read and write
 * isolation, idempotent create, optimistic update, roles before validation, shape validation, ids-only events, flag OFF = 404 over HTTP.
 * Each module subclass calls {@link #boot} once and adds its own module-specific tests.
 */
public abstract class ClinicFormsTestBase {
    protected static EmbeddedPostgres pg;
    protected static JdbcTemplate app;
    protected static RlsTenantScopedTransactions tx;
    protected static PatientService patients;
    protected static ClinicFormService service;
    protected static MockMvc mvc;
    protected static String base;
    protected static String table;
    protected static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Clock CLOCK = Clock.systemUTC();

    /** Starts the database for one module; tenants t1..t9 exist, the module flag is ON only for t9 (HTTP tests). */
    protected static void boot(ClinicFormSpec spec, String urlBase, BiFunction<ClinicFormService, JdbcTenantFeatureFlags, ClinicFormsController> controller) throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ClinicFormsTestBase.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cf_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'cf_t' || g, 'T' || g FROM generate_series(1, 9) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('cf_t9','" + spec.flag() + "',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cf_login", "postgres"), "cf_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        service = new ClinicFormService(spec, tx, new JdbcClinicFormRepository(app), new PatientAccessPatientDirectory(patients), new OutboxSpecialtiesEvents(app), new JdbcIdempotencyKeys(app), CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(controller.apply(service, flags)).setControllerAdvice(new SpecialtiesProblemAdvice()).build();
        base = urlBase;
        table = spec.table();
    }

    @AfterAll
    static void stop() throws Exception { if (pg != null) pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    /** A patient form type of the module (not facility-level, not read-restricted). */
    protected abstract String patientFormType();

    protected static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    protected static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "admin", "f1"), "f1", new Patient(null, null, null, null, "Synthetic Patient", 40, Patient.Gender.FEMALE, "+237600000011", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    protected static JsonNode obj(String json) { return JSON.readTree(json); }

    protected static int count(TenantContext c, String sql) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class)); }

    protected static void kind(ThrowingCallable call, Kind k) { assertThatThrownBy(call).isInstanceOf(SpecialtiesException.class).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(k); }

    protected static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    @Test
    void createIsIdempotentValidatedAndTheEventCarriesIdsOnly() {
        var c = ctx("cf_t1", "clinician", "f1");
        var p = patient("cf_t1");
        var in = new Input(p.id(), null, patientFormType(), "  synthetic note SECRETNOTE ", obj("{\"item\":\"SECRETANSWER\",\"n\":[1,2]}"));
        var f = service.create(c, in, "k1");
        assertThat(f.notes()).isEqualTo("synthetic note SECRETNOTE");
        assertThat(f.facilityId()).isEqualTo("f1");
        assertThat(service.create(c, in, "k1").id()).isEqualTo(f.id());
        assertThat(count(c, "select count(*) from " + table)).isEqualTo(1);
        kind(() -> service.create(c, new Input(p.id(), null, patientFormType(), "other", null), "k1"), Kind.IDEMPOTENCY_CONFLICT);
        String payload = tx.execute(c, () -> app.queryForObject("select payload::text from platform.outbox_events where aggregate_id = ?", String.class, f.id()));
        assertThat(payload).contains(f.id()).doesNotContain("SECRET").doesNotContain(patientFormType());
        // shape validation only
        kind(() -> service.create(c, new Input(p.id(), null, "not_a_form", null, null), "k2"), Kind.INVALID);
        kind(() -> service.create(c, new Input(p.id(), null, patientFormType(), null, obj("[1]")), "k3"), Kind.INVALID);
        kind(() -> service.create(c, new Input(p.id(), null, patientFormType(), null, obj("{\"a\":{\"b\":{\"c\":{\"d\":{\"e\":{\"f\":{\"g\":{\"h\":{\"i\":1}}}}}}}}}")), "k4"), Kind.INVALID);
        kind(() -> service.create(c, new Input(null, null, patientFormType(), null, null), "k5"), Kind.INVALID);
        kind(() -> service.create(c, new Input("ghost", null, patientFormType(), null, null), "k6"), Kind.NOT_FOUND);
    }

    @Test
    void rolesAreCheckedBeforeValidationAndUpdatesAreVersioned() {
        var c = ctx("cf_t2", "clinician", "f1");
        var p = patient("cf_t2");
        kind(() -> service.create(ctx("cf_t2", "admin", "f1"), new Input(null, null, "garbage", null, null), "x"), Kind.FORBIDDEN);   // role first, not INVALID
        kind(() -> service.get(ctx("cf_t2", "saas_admin", "f1"), "any"), Kind.FORBIDDEN);
        var f = service.create(c, new Input(p.id(), null, patientFormType(), "v1", null), "u1");
        var g = service.update(c, f.id(), 1, new ClinicFormService.Update("v2", obj("{\"x\":1}")));
        assertThat(g.version()).isEqualTo(2);
        assertThat(service.get(ctx("cf_t2", "admin", "f1"), f.id()).notes()).isEqualTo("v2");
        kind(() -> service.update(c, f.id(), 1, new ClinicFormService.Update("stale", null)), Kind.PRECONDITION_FAILED);
        kind(() -> service.update(ctx("cf_t2", "admin", "f1"), f.id(), 2, new ClinicFormService.Update("no", null)), Kind.FORBIDDEN);
        assertThat(count(c, "select count(*) from platform.outbox_events where aggregate_id = '" + f.id() + "'")).isEqualTo(2);
        var counts = service.countsByType(c, Instant.now().minusSeconds(3600), Instant.now().plusSeconds(60));
        assertThat(counts).containsEntry(patientFormType(), 1L);
        kind(() -> service.countsByType(c, Instant.now(), Instant.now().minusSeconds(1)), Kind.INVALID);
    }

    @Test
    void rlsIsolatesReadsAndWritesAndRecordsAreNeverDeleted() {
        var c = ctx("cf_t3", "clinician", "f1");
        var p = patient("cf_t3");
        var f = service.create(c, new Input(p.id(), null, patientFormType(), null, null), "r1");
        var other = ctx("cf_t4", "clinician", "*");
        assertThat(service.list(other, null, null, null, 10).items()).isEmpty();
        kind(() -> service.get(other, f.id()), Kind.NOT_FOUND);
        assertThat(tx.execute(other, () -> app.update("update " + table + " set notes = 'x' where id = ?", f.id()))).isZero();   // RLS hides the row from writes
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into " + table + " (tenant_id, id, patient_id, form_type, created_by_actor, created_at, updated_by_actor, updated_at) values ('cf_t3','x','p',?,'a',now(),'a',now())", patientFormType()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from " + table))).isInstanceOf(Exception.class);
        var f2 = ctx("cf_t3", "clinician", "f2");
        assertThat(service.list(f2, null, null, null, 10).items()).isEmpty();
        kind(() -> service.get(f2, f.id()), Kind.FACILITY_FORBIDDEN);
        service.create(c, new Input(p.id(), null, patientFormType(), null, null), "r2");
        var page = service.list(c, p.id(), null, null, 1);
        assertThat(page.nextCursor()).isNotNull();
        assertThat(service.list(c, p.id(), null, page.nextCursor(), 1).items()).hasSize(1);
        kind(() -> service.list(c, null, null, "!!bad", 1), Kind.INVALID);
    }

    @Test
    void httpGateFlagKeyRolesAndIfMatch() throws Exception {
        var p = patient("cf_t9");
        TenantContextHolder.set(ctx("cf_t5", "clinician", "*"));
        mvc.perform(get(base + "/records")).andExpect(status().isNotFound());                                    // flag off
        TenantContextHolder.set(ctx("cf_t9", "admin", "*"));
        send(base + "/records", "{\"formType\":\"nope\"}", null).andExpect(status().isForbidden());              // role before validation
        TenantContextHolder.set(ctx("cf_t9", "clinician", "*"));
        String body = "{\"patientId\":\"" + p.id() + "\",\"formType\":\"" + patientFormType() + "\",\"answers\":{\"q\":\"a\"}}";
        send(base + "/records", body, null).andExpect(status().isBadRequest());
        JsonNode created = JSON.readTree(send(base + "/records", body, "h1").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        String id = created.get("id").asString();
        assertThat(created.get("answers").get("q").asString()).isEqualTo("a");
        mvc.perform(get(base + "/records/" + id)).andExpect(status().isOk());
        mvc.perform(put(base + "/records/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"notes\":\"n\"}")).andExpect(status().isBadRequest());
        mvc.perform(put(base + "/records/" + id).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON).content("{\"notes\":\"n\"}")).andExpect(status().isOk());
        mvc.perform(put(base + "/records/" + id).header("If-Match", "1").contentType(MediaType.APPLICATION_JSON).content("{\"notes\":\"n\"}")).andExpect(status().isPreconditionFailed());
        mvc.perform(get(base + "/reports/record-counts").param("from", "2020-01-01T00:00:00Z").param("to", "2100-01-01T00:00:00Z")).andExpect(status().isOk());
        mvc.perform(get(base + "/reports/record-counts").param("from", "yesterday").param("to", "2100-01-01T00:00:00Z")).andExpect(status().isBadRequest());
    }
}
