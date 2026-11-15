package com.opeshealth.patient_access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_access.api.consent.ConsentRecordsController;
import com.opeshealth.patient_access.application.consent.ConsentRegister;
import com.opeshealth.patient_access.infrastructure.consent.ConsentRegisterConfig;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.api.FormRegisterProblemAdvice;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.forms.FormRegister.*;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.forms.FormRegisterService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcFormRegisterStore;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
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

/** Module 4 consent (D504) on real PostgreSQL as the NOBYPASSRLS app role: RLS read/write isolation, idempotency, roles, workflow, flag gate. */
class ConsentRegisterTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static FormRegisterService consents;
    private static MockMvc mvc;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ConsentRegisterTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cr_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_cr1','C1'),('ten_cr2','C2'),('ten_cr3','C3')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_cr1','api.consent',true),('ten_cr2','api.consent',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cr_login", "postgres"), "cr_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var dir = ConsentRegisterConfig.patients(patients);
        var store = new JdbcFormRegisterStore(app);
        var idem = new JdbcIdempotencyKeys(app);
        consents = new FormRegisterService(ConsentRegister.SPEC, tx, store, dir, idem, CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new ConsentRecordsController(consents, flags))
                .setControllerAdvice(new FormRegisterProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "admin", "f1"), "f1", new Patient(null, null, null, null, "Synthetic Consent Patient", 40, Patient.Gender.FEMALE, "+237600000011", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static CreateInput req(String patientId, String formType) { return new CreateInput(patientId, null, formType, "v1", Map.of("synthetic", "yes"), "note"); }

    @Test
    void consentIsShownExplainedSignedByNamedSignatoriesAndWithdrawable() {
        var c = ctx("ten_cr1", "admin", "f1");
        var p = patient("ten_cr1");
        FormRecord r = consents.create(c, new CreateInput(p.id(), null, "hiv_testing_consent", "fr-2026-01", Map.of("language", "fr"), null), "cr-k1");
        assertThat(r.stage()).isEqualTo("shown");
        assertThat(r.formVersion()).isEqualTo("fr-2026-01");
        assertThat(fail(() -> consents.withdraw(c, r.id(), 1, "x"))).isEqualTo(Kind.STATE_CONFLICT);   // not signed yet
        FormRecord e = consents.advance(c, r.id(), 1, "explained", null);
        assertThat(fail(() -> consents.advance(c, e.id(), e.version(), "signed", null))).isEqualTo(Kind.INVALID);   // nobody named
        assertThat(fail(() -> consents.advance(c, e.id(), e.version(), "signed", List.of(new Signatory("doctor", "X"))))).isEqualTo(Kind.INVALID);
        FormRecord s = consents.advance(c, e.id(), e.version(), "signed", List.of(new Signatory("patient", "Synthetic Patient"), new Signatory("witness", "Synthetic Witness")));
        assertThat(s.signedByActor()).isEqualTo("u-admin-ten_cr1");
        assertThat(s.signatories()).hasSize(2);
        assertThat(fail(() -> consents.update(c, s.id(), s.version(), new UpdateInput(Map.of(), "edit")))).isEqualTo(Kind.STATE_CONFLICT);
        FormRecord w = consents.withdraw(ctx("ten_cr1", "clinician", "f1"), s.id(), s.version(), "patient changed mind (synthetic)");
        assertThat(w.withdrawnByActor()).isEqualTo("u-clinician-ten_cr1");
        assertThat(w.withdrawnAt()).isNotNull();
        assertThat(fail(() -> consents.withdraw(c, w.id(), w.version(), null))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(consents.get(c, r.id()).signatories()).extracting(Signatory::role).containsExactly("patient", "witness");
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from platform.outbox_events where aggregate_id = ? and event_type like 'patient_access.consent_record.%'", Integer.class, r.id()))).isEqualTo(4);
    }

    @Test
    void idempotencyRolesValidationAndRls() {
        var c = ctx("ten_cr1", "clinician", "f1");
        var p = patient("ten_cr1");
        FormRecord a = consents.create(c, new CreateInput(p.id(), null, "general_consent_to_treat", null, Map.of(), null), "cr-k2");
        assertThat(consents.create(c, new CreateInput(p.id(), null, "general_consent_to_treat", null, Map.of(), null), "cr-k2").id()).isEqualTo(a.id());
        assertThat(fail(() -> consents.create(c, new CreateInput(p.id(), null, "do_not_resuscitate_order", null, Map.of(), null), "cr-k2"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> consents.create(c, new CreateInput(p.id(), null, "made_up", null, Map.of(), null), "cr-k3"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> consents.create(c, new CreateInput(null, "f1", "general_consent_to_treat", null, Map.of(), null), "cr-k4"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> consents.create(ctx("ten_cr1", "saas_admin", "*"), null, "cr-k5"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> consents.get(ctx("ten_cr1", "patient", "f1"), a.id()))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> consents.update(c, a.id(), 9, new UpdateInput(Map.of(), null)))).isEqualTo(Kind.VERSION_CONFLICT);
        // RLS
        var other = ctx("ten_cr2", "clinician", "*");
        assertThat(fail(() -> consents.get(other, a.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(tx.execute(other, () -> app.queryForObject("select count(*) from patient_access.consent_record where tenant_id = 'ten_cr1'", Integer.class))).isZero();
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into patient_access.consent_record (tenant_id, id, patient_id, form_type, stage, created_by_actor, created_at, updated_at) "
                + "values ('ten_cr1','evil','p','general_consent_to_treat','shown','x',now(),now())"))).hasStackTraceContaining("row-level security");
        assertThat(tx.execute(other, () -> app.update("update patient_access.consent_record set notes = 'x' where id = ?", a.id()))).isZero();
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from patient_access.consent_record where id = ?", a.id()))).hasStackTraceContaining("permission denied");
    }

    @Test
    void httpFlagGateAndContract() throws Exception {
        var p = patient("ten_cr2");
        TenantContextHolder.set(ctx("ten_cr3", "admin", "f1"));
        mvc.perform(get("/api/v1/patient-access/consent-records")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_cr2", "admin", "f1"));
        String body = "{\"patientId\":\"" + p.id() + "\",\"formType\":\"contrast_media_consent\"}";
        mvc.perform(post("/api/v1/patient-access/consent-records").contentType(MediaType.APPLICATION_JSON).content(body).header("Idempotency-Key", "cr-h1")).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/patient-access/consent-records/summary")).andExpect(status().isOk());
        // spec and controller agree
        var spec = tools.jackson.databind.json.JsonMapper.builder().build().readTree(java.nio.file.Files.readString(java.nio.file.Path.of("openapi/opes-v1.json")));
        java.util.Set<String> declared = new java.util.TreeSet<>(), implemented = new java.util.TreeSet<>();
        for (var e : spec.get("paths").properties()) if (e.getKey().startsWith("/api/v1/patient-access/consent-records")) for (var op : e.getValue().properties()) declared.add(op.getKey().toUpperCase() + " " + e.getKey());
        String base = ConsentRecordsController.class.getAnnotation(org.springframework.web.bind.annotation.RequestMapping.class).value()[0];
        for (var m : ConsentRecordsController.class.getDeclaredMethods()) {
            if (m.getAnnotation(org.springframework.web.bind.annotation.GetMapping.class) instanceof org.springframework.web.bind.annotation.GetMapping g) implemented.add("GET " + base + (g.value().length == 0 ? "" : g.value()[0]));
            if (m.getAnnotation(org.springframework.web.bind.annotation.PostMapping.class) instanceof org.springframework.web.bind.annotation.PostMapping g) implemented.add("POST " + base + (g.value().length == 0 ? "" : g.value()[0]));
            if (m.getAnnotation(org.springframework.web.bind.annotation.PutMapping.class) instanceof org.springframework.web.bind.annotation.PutMapping g) implemented.add("PUT " + base + (g.value().length == 0 ? "" : g.value()[0]));
        }
        assertThat(implemented).hasSize(7).containsExactlyInAnyOrderElementsOf(declared);
    }
}
