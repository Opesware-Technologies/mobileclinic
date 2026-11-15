package com.opeshealth.diagnostics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.diagnostics.api.pathology.PathologyRecordsController;
import com.opeshealth.diagnostics.api.procedures.ProcedureRecordsController;
import com.opeshealth.diagnostics.application.pathology.PathologyRegister;
import com.opeshealth.diagnostics.application.procedures.ProcedureRegister;
import com.opeshealth.diagnostics.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.diagnostics.infrastructure.registers.DiagnosticsRegistersConfig;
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

/** Modules 13 and 15 (D501, D502) on real PostgreSQL as the NOBYPASSRLS app role: RLS read/write isolation, idempotency, roles, workflow, flag gate. */
class DiagnosticRegistersTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static FormRegisterService pathology;
    private static FormRegisterService procedures;
    private static MockMvc mvc;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(DiagnosticRegistersTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE dr_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_dr1','D1'),('ten_dr2','D2'),('ten_dr3','D3')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_dr1','api.anatomic_pathology',true),('ten_dr1','api.procedure_diagnostics',true),"
                    + "('ten_dr2','api.anatomic_pathology',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("dr_login", "postgres"), "dr_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var dir = DiagnosticsRegistersConfig.patients(new PatientAccessPatientDirectory(patients));
        var store = new JdbcFormRegisterStore(app);
        var idem = new JdbcIdempotencyKeys(app);
        pathology = new FormRegisterService(PathologyRegister.SPEC, tx, store, dir, idem, CLOCK);
        procedures = new FormRegisterService(ProcedureRegister.SPEC, tx, store, dir, idem, CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new PathologyRecordsController(pathology, flags), new ProcedureRecordsController(procedures, flags))
                .setControllerAdvice(new FormRegisterProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "admin", "f1"), "f1", new Patient(null, null, null, null, "Synthetic Diag Patient", 40, Patient.Gender.FEMALE, "+237600000011", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static CreateInput req(String patientId, String formType) { return new CreateInput(patientId, null, formType, "v1", Map.of("synthetic", "yes"), "note"); }

    @Test
    void pathologyWorkflowSignsWithTheVerifiedActorAndFreezesTheBody() {
        var c = ctx("ten_dr1", "clinician", "f1");
        var p = patient("ten_dr1");
        FormRecord r = pathology.create(c, req(p.id(), "grossing_worksheet"), "dr-k1");
        assertThat(r.stage()).isEqualTo("specimen_received");
        assertThat(r.facilityId()).isEqualTo("f1");
        assertThat(r.createdByActor()).isEqualTo("u-clinician-ten_dr1");
        // only one step forward
        assertThat(fail(() -> pathology.advance(c, r.id(), 1, "microscopy", null))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> pathology.advance(c, r.id(), 7, "grossing", null))).isEqualTo(Kind.VERSION_CONFLICT);
        FormRecord x = r;
        for (String st : List.of("grossing", "blocks_and_slides", "microscopy")) x = pathology.advance(c, x.id(), x.version(), st, null);
        assertThat(x.signedAt()).isNull();
        // pathology names no signatories
        FormRecord y = x;
        assertThat(fail(() -> pathology.advance(c, y.id(), y.version(), "report_signed", List.of(new Signatory("witness", "A"))))).isEqualTo(Kind.INVALID);
        FormRecord signed = pathology.advance(c, x.id(), x.version(), "report_signed", null);
        assertThat(signed.signedByActor()).isEqualTo("u-clinician-ten_dr1");
        assertThat(signed.signedAt()).isNotNull();
        assertThat(fail(() -> pathology.update(c, signed.id(), signed.version(), new UpdateInput(Map.of("a", 1), null)))).isEqualTo(Kind.STATE_CONFLICT);
        FormRecord archived = pathology.advance(c, signed.id(), signed.version(), "archived", null);
        assertThat(archived.signedByActor()).isEqualTo("u-clinician-ten_dr1");
        assertThat(pathology.get(c, r.id()).stage()).isEqualTo("archived");
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from platform.outbox_events where aggregate_id = ? and event_type like 'diagnostics.pathology_record.%'", Integer.class, r.id()))).isEqualTo(6);
        assertThat(pathology.counts(c)).anyMatch(k -> k.formType().equals("grossing_worksheet") && "archived".equals(k.stage()) && k.count() >= 1);
    }

    @Test
    void idempotentCreateAndValidationAndRoles() {
        var c = ctx("ten_dr1", "clinician", "f1");
        var p = patient("ten_dr1");
        FormRecord a = procedures.create(c, req(p.id(), "spirometry_pft_report"), "dr-k2");
        FormRecord b = procedures.create(c, req(p.id(), "spirometry_pft_report"), "dr-k2");
        assertThat(b.id()).isEqualTo(a.id());
        assertThat(fail(() -> procedures.create(c, req(p.id(), "ecg_holter_interpretation"), "dr-k2"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(a.stage()).isEqualTo("ordered");
        // validation
        assertThat(fail(() -> procedures.create(c, req(p.id(), "inr_chart"), "dr-k3"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> procedures.create(c, req(null, "spirometry_pft_report"), "dr-k4"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> procedures.create(c, req("nope", "spirometry_pft_report"), "dr-k5"))).isEqualTo(Kind.NOT_FOUND);
        // the equipment log needs no patient, but a facility the actor may use
        FormRecord log = procedures.create(c, new CreateInput(null, "f1", "endoscope_reprocessing_log", null, Map.of(), null), "dr-k6");
        assertThat(log.patientId()).isNull();
        assertThat(fail(() -> procedures.create(c, new CreateInput(null, "f9", "endoscope_reprocessing_log", null, Map.of(), null), "dr-k7"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        // roles are checked before the body: an admin may read but not write, even with an invalid body
        var admin = ctx("ten_dr1", "admin", "f1");
        assertThat(fail(() -> procedures.create(admin, null, "dr-k8"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(procedures.get(admin, a.id()).id()).isEqualTo(a.id());
        assertThat(fail(() -> procedures.get(ctx("ten_dr1", "patient", "f1"), a.id()))).isEqualTo(Kind.FORBIDDEN);
        // another facility cannot read it
        assertThat(fail(() -> procedures.get(ctx("ten_dr1", "clinician", "f2"), a.id()))).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }

    @Test
    void rlsIsolatesReadsAndWrites() {
        var c1 = ctx("ten_dr1", "clinician", "*");
        var p = patient("ten_dr1");
        FormRecord r = pathology.create(c1, req(p.id(), "frozen_section_report"), "dr-k9");
        var c2 = ctx("ten_dr2", "clinician", "*");
        assertThat(fail(() -> pathology.get(c2, r.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(pathology.list(c2, new Filter(null, null, null), null, 50).items()).noneMatch(x -> x.id().equals(r.id()));
        assertThat(tx.execute(c2, () -> app.queryForObject("select count(*) from diagnostics.pathology_record where tenant_id = 'ten_dr1'", Integer.class))).isZero();
        // write isolation: tenant 2's transaction cannot insert or update a tenant 1 row
        assertThatThrownBy(() -> tx.execute(c2, () -> app.update("insert into diagnostics.pathology_record (tenant_id, id, patient_id, form_type, stage, created_by_actor, created_at, updated_at) "
                + "values ('ten_dr1','evil','p','frozen_section_report','grossing','x',now(),now())"))).hasStackTraceContaining("row-level security");
        assertThat(tx.execute(c2, () -> app.update("update diagnostics.pathology_record set notes = 'x' where id = ?", r.id()))).isZero();
        assertThatThrownBy(() -> tx.execute(c1, () -> app.update("delete from diagnostics.pathology_record where id = ?", r.id()))).hasStackTraceContaining("permission denied");
    }

    @Test
    void httpFlagOffIs404AndCreateNeedsIdempotencyKey() throws Exception {
        var p = patient("ten_dr2");
        TenantContextHolder.set(ctx("ten_dr2", "clinician", "f1"));
        mvc.perform(get("/api/v1/diagnostics/procedure-records")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/diagnostics/pathology-records")).andExpect(status().isOk());
        String body = "{\"patientId\":\"" + p.id() + "\",\"formType\":\"microscopic_pathology_report\",\"answers\":{\"k\":\"v\"}}";
        mvc.perform(post("/api/v1/diagnostics/pathology-records").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/diagnostics/pathology-records").contentType(MediaType.APPLICATION_JSON).content(body).header("Idempotency-Key", "dr-h1")).andExpect(status().isCreated());
        TenantContextHolder.set(ctx("ten_dr2", "admin", "f1"));
        mvc.perform(post("/api/v1/diagnostics/pathology-records").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_dr3", "clinician", "f1"));
        mvc.perform(get("/api/v1/diagnostics/pathology-records/summary")).andExpect(status().isNotFound());
    }
}
