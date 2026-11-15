package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.outpatient_clinical.api.inbox.ClinicianInboxTasksController;
import com.opeshealth.outpatient_clinical.application.inbox.InboxRepository;
import com.opeshealth.outpatient_clinical.application.inbox.InboxService;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.*;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.outpatient_clinical.infrastructure.inbox.JdbcInboxRepository;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.api.FormRegisterProblemAdvice;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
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

/** Module 6 clinician inbox (D505) on real PostgreSQL as the NOBYPASSRLS app role: RLS read/write isolation, idempotency, roles, workflow, flag gate. */
class ClinicianInboxTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static InboxService inbox;
    private static MockMvc mvc;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ClinicianInboxTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ib_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_ib1','I1'),('ten_ib2','I2'),('ten_ib3','I3')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_ib1','api.clinician_inbox',true),('ten_ib2','api.clinician_inbox',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ib_login", "postgres"), "ib_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        inbox = new InboxService(tx, new JdbcInboxRepository(app), new PatientAccessPatientDirectory(patients), new OutboxOutpatientEvents(app), idem, CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new ClinicianInboxTasksController(inbox, flags))
                .setControllerAdvice(new FormRegisterProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "admin", "f1"), "f1", new Patient(null, null, null, null, "Synthetic Inbox Patient", 40, Patient.Gender.FEMALE, "+237600000011", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }


    private static InboxService.CreateInput in(String patientId, String code) {
        return new InboxService.CreateInput(patientId, TaskType.RESULT_SIGN_OFF, Priority.CRITICAL, "u-clinician-ten_ib1", code, "Synthetic result to sign", "Resultat synthetique a signer");
    }

    @Test
    void signPortsTheTypeScriptRecordWithTheVerifiedSigner() {
        var admin = ctx("ten_ib1", "admin", "f1");
        var p = patient("ten_ib1");
        InboxTask t = inbox.create(admin, in(p.id(), "INB-T-1"), "ib-k1");
        assertThat(t.status()).isEqualTo(Status.PENDING);
        assertThat(t.facilityId()).isEqualTo("f1");
        // an admin may create but not sign
        assertThat(fail(() -> inbox.sign(admin, t.id(), 1))).isEqualTo(Kind.FORBIDDEN);
        var doc = ctx("ten_ib1", "clinician", "f1");
        assertThat(fail(() -> inbox.sign(doc, t.id(), 5))).isEqualTo(Kind.VERSION_CONFLICT);
        InboxTask s = inbox.sign(doc, t.id(), 1);
        assertThat(s.status()).isEqualTo(Status.SIGNED);
        assertThat(s.signedBy()).isEqualTo("u-clinician-ten_ib1");
        assertThat(s.signedAt()).isNotNull();
        assertThat(inbox.get(admin, t.id()).signedBy()).isEqualTo("u-clinician-ten_ib1");
        assertThat(fail(() -> inbox.sign(doc, t.id(), 2))).isEqualTo(Kind.STATE_CONFLICT);   // the first signer is never overwritten
        assertThat(inbox.list(doc, new InboxRepository.Filter(null, "u-clinician-ten_ib1", Status.SIGNED, null), null, 50).items()).extracting(InboxTask::id).contains(t.id());
        assertThat(inbox.counts(doc)).anyMatch(c -> c.taskType().equals("result_sign_off") && c.status().equals("signed") && c.count() >= 1);
        assertThat(tx.execute(doc, () -> app.queryForObject("select count(*) from platform.outbox_events where aggregate_id = ? and event_type like 'outpatient_clinical.clinician_inbox_task.%'", Integer.class, t.id()))).isEqualTo(2);
    }

    @Test
    void idempotencyValidationRolesAndRls() {
        var c = ctx("ten_ib1", "clinician", "f1");
        var p = patient("ten_ib1");
        InboxTask a = inbox.create(c, in(p.id(), null), "ib-k2");
        assertThat(inbox.create(c, in(p.id(), null), "ib-k2").id()).isEqualTo(a.id());
        assertThat(fail(() -> inbox.create(c, in(p.id(), "OTHER"), "ib-k2"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> inbox.create(c, new InboxService.CreateInput(p.id(), null, Priority.HIGH, "u", null, "e", "f"), "ib-k3"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> inbox.create(c, new InboxService.CreateInput(p.id(), TaskType.VERBAL_ORDER, Priority.HIGH, "u", null, " ", "f"), "ib-k4"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> inbox.create(c, in("nope", null), "ib-k5"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> inbox.create(ctx("ten_ib1", "saas_admin", "*"), null, "ib-k6"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> inbox.get(ctx("ten_ib1", "clinician", "f2"), a.id()))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        var other = ctx("ten_ib2", "clinician", "*");
        assertThat(fail(() -> inbox.get(other, a.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(tx.execute(other, () -> app.queryForObject("select count(*) from outpatient_clinical.clinician_inbox_task where id = ?", Integer.class, a.id()))).isZero();
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into outpatient_clinical.clinician_inbox_task (tenant_id, id, task_type, priority, patient_id, assigned_clinician, summary_en, summary_fr, status, created_by, created_at, updated_at) "
                + "values ('ten_ib1','evil','verbal_order','high','p','u','e','f','pending','x',now(),now())"))).hasStackTraceContaining("row-level security");
        assertThat(tx.execute(other, () -> app.update("update outpatient_clinical.clinician_inbox_task set status = 'escalated' where id = ?", a.id()))).isZero();
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from outpatient_clinical.clinician_inbox_task where id = ?", a.id()))).hasStackTraceContaining("permission denied");
    }

    @Test
    void httpFlagGateRoleBeforeBodyAndSign() throws Exception {
        var p = patient("ten_ib2");
        TenantContextHolder.set(ctx("ten_ib3", "clinician", "f1"));
        mvc.perform(get("/api/v1/outpatient-clinical/clinician-inbox-tasks")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_ib2", "patient", "f1"));
        mvc.perform(post("/api/v1/outpatient-clinical/clinician-inbox-tasks").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_ib2", "clinician", "f1"));
        String body = "{\"patientId\":\"" + p.id() + "\",\"taskType\":\"resident_cosign\",\"priority\":\"routine\",\"assignedClinician\":\"u-clinician-ten_ib2\",\"summaryEn\":\"e\",\"summaryFr\":\"f\"}";
        mvc.perform(post("/api/v1/outpatient-clinical/clinician-inbox-tasks").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        String created = mvc.perform(post("/api/v1/outpatient-clinical/clinician-inbox-tasks").contentType(MediaType.APPLICATION_JSON).content(body).header("Idempotency-Key", "ib-h1"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = tools.jackson.databind.json.JsonMapper.builder().build().readTree(created).get("id").asString();
        mvc.perform(post("/api/v1/outpatient-clinical/clinician-inbox-tasks/" + id + "/sign").header("If-Match", "1")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/outpatient-clinical/clinician-inbox-tasks/" + id + "/sign").header("If-Match", "2")).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/outpatient-clinical/clinician-inbox-tasks?status=bogus")).andExpect(status().isBadRequest());
    }
}
