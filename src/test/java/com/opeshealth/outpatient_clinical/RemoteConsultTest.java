package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.outpatient_clinical.api.OutpatientProblemAdvice;
import com.opeshealth.outpatient_clinical.api.RemoteConsultsController;
import com.opeshealth.outpatient_clinical.application.FollowUpService;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.application.RemoteConsultService;
import com.opeshealth.outpatient_clinical.application.RemoteConsultService.CreateInput;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.outpatient_clinical.domain.RemoteConsult;
import com.opeshealth.outpatient_clinical.domain.RemoteConsult.Priority;
import com.opeshealth.outpatient_clinical.domain.RemoteConsult.Status;
import com.opeshealth.outpatient_clinical.infrastructure.JdbcConsultRepository;
import com.opeshealth.outpatient_clinical.infrastructure.JdbcOutpatientRepository;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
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
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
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

/** Remote consultations on real PostgreSQL as the NOBYPASSRLS app role (RLS read and write isolation, roles, facility scope, idempotency, escalation, DB constraints, HTTP). */
class RemoteConsultTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static RemoteConsultService consults;
    private static FollowUpService followUps;
    private static MockMvc mvc;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(RemoteConsultTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE rc_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_rc1','R1'),('ten_rc2','R2'),('ten_rcoff','Off')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_rc1','api.outpatient_clinical',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("rc_login", "postgres"), "rc_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var repo = new JdbcOutpatientRepository(app);
        var dir = new PatientAccessPatientDirectory(patients);
        var events = new OutboxOutpatientEvents(app);
        var idem = new JdbcIdempotencyKeys(app);
        consults = new RemoteConsultService(tx, new JdbcConsultRepository(app), repo, dir, events, idem, CLOCK);
        followUps = new FollowUpService(tx, repo, dir, events, CLOCK);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        mvc = MockMvcBuilders.standaloneSetup(new RemoteConsultsController(consults, flags)).setControllerAdvice(new OutpatientProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static Patient reg(TenantContext c, String facility, String name) {
        return patients.register(c, facility, new Patient(null, null, null, null, name, 40, Patient.Gender.FEMALE, "+237600000050", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static CreateInput in(String patientId, Priority p) { return new CreateInput(patientId, "Dr. Req", "Dr. Cons", p, RemoteConsult.Type.AUDIO, "Cardiology opinion", "https://meet.example/room/1"); }

    private static int count(TenantContext c, String sql, Object... a) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class, a)); }

    @Test
    void createsQueuedAndAnyStatusMayFollowAnyOther() {
        TenantContext c = ctx("ten_rc1", "clinician", "*");
        Patient p = reg(c, "fac_rc", "Consult One");
        RemoteConsult r = consults.create(c, in(p.id(), Priority.URGENT), "k-1");
        assertThat(r.status()).isEqualTo(Status.QUEUED);
        assertThat(r.patientName()).isEqualTo("Consult One");                    // snapshot from patient_access
        assertThat(r.clinicNumber()).isEqualTo(p.clinicNumber());
        assertThat(r.facilityId()).isEqualTo("fac_rc");
        assertThat(r.requestedAt()).isNotNull();
        assertThat(r.completedAt()).isNull();
        // TypeScript: queued -> completed directly, completed -> active, active -> canceled, canceled -> queued: all allowed
        var done = consults.updateStatus(c, r.id(), Status.COMPLETED, "Advice given", 12);
        assertThat(done.status()).isEqualTo(Status.COMPLETED);
        assertThat(done.completedAt()).isNotNull();
        assertThat(done.consultationNotes()).isEqualTo("Advice given");
        assertThat(done.durationMinutes()).isEqualTo(12);
        // notes and duration are kept when not supplied (TypeScript only overwrites when !== undefined)
        var reopened = consults.updateStatus(c, r.id(), Status.ACTIVE, null, null);
        assertThat(reopened.consultationNotes()).isEqualTo("Advice given");
        assertThat(reopened.durationMinutes()).isEqualTo(12);
        assertThat(reopened.completedAt()).as("TypeScript never clears completedAt").isEqualTo(done.completedAt());
        assertThat(consults.updateStatus(c, r.id(), Status.CANCELED, "Canceled by clinician.", null).status()).isEqualTo(Status.CANCELED);
        assertThat(consults.updateStatus(c, r.id(), Status.QUEUED, null, null).status()).isEqualTo(Status.QUEUED);
        assertThat(count(c, "select count(*) from platform.outbox_events where event_type like 'outpatient_clinical.remote_consult.%' and aggregate_id = ?", r.id())).isEqualTo(5);
    }

    @Test
    void requesterDefaultsToTheAuthenticatedActorAndInputIsValidated() {
        TenantContext c = ctx("ten_rc1", "clinician", "*");
        Patient p = reg(c, "fac_rc", "Consult Two");
        var r = consults.create(c, new CreateInput(p.id(), null, null, Priority.ROUTINE, null, "Second opinion", null), "k-2");
        assertThat(r.requestingClinician()).isEqualTo("u-clinician");            // no hard-coded doctor name (TypeScript defect)
        assertThat(r.meetingUrl()).isNull();                                      // no fabricated meeting host (TypeScript defect)
        assertThatThrownBy(() -> consults.create(c, new CreateInput(p.id(), null, null, Priority.ROUTINE, null, "  ", null), "k-2b")).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> consults.create(c, new CreateInput(p.id(), null, null, null, null, "x", null), "k-2c")).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> consults.create(c, in("no-such-patient", Priority.ROUTINE), "k-2d")).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.NOT_FOUND);
        assertThatThrownBy(() -> consults.updateStatus(c, r.id(), Status.COMPLETED, null, 0)).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> consults.updateStatus(c, "unknown-id", Status.ACTIVE, null, null)).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.NOT_FOUND);   // TypeScript returned false silently
    }

    @Test
    void idempotentRetryReturnsTheOriginalAndDifferentBodyConflicts() {
        TenantContext c = ctx("ten_rc1", "clinician", "*");
        Patient p = reg(c, "fac_rc", "Idem Consult");
        var a = consults.create(c, in(p.id(), Priority.ROUTINE), "same");
        var b = consults.create(c, in(p.id(), Priority.ROUTINE), "same");
        assertThat(b.id()).isEqualTo(a.id());
        assertThat(count(c, "select count(*) from outpatient_clinical.remote_consult where patient_id = ?", p.id())).isEqualTo(1);
        assertThatThrownBy(() -> consults.create(c, in(p.id(), Priority.EMERGENCY), "same")).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
    }

    @Test
    void rolesAndFacilityScope() {
        TenantContext admin = ctx("ten_rc1", "admin", "*");
        Patient p = reg(admin, "fac_scope_a", "Scoped");
        var r = consults.create(admin, in(p.id(), Priority.ROUTINE), "k-3");
        TenantContext other = ctx("ten_rc1", "clinician", "fac_scope_b");
        assertThatThrownBy(() -> consults.get(other, r.id())).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThatThrownBy(() -> consults.updateStatus(other, r.id(), Status.ACTIVE, null, null)).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(consults.list(other, null, p.id(), null, 50).items()).isEmpty();
        assertThat(consults.list(ctx("ten_rc1", "clinician", "fac_scope_a"), null, p.id(), null, 50).items()).hasSize(1);
        TenantContext nurse = ctx("ten_rc1", "nurse", "*");
        assertThatThrownBy(() -> consults.create(nurse, in(p.id(), Priority.ROUTINE), "k-3n")).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> consults.list(nurse, null, null, null, 10)).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.FORBIDDEN);
    }

    @Test
    void tenantIsolationOnReadAndWrite() {
        TenantContext t1 = ctx("ten_rc1", "clinician", "*");
        TenantContext t2 = ctx("ten_rc2", "clinician", "*");
        Patient p = reg(t1, "fac_iso", "Iso");
        var r = consults.create(t1, in(p.id(), Priority.ROUTINE), "k-4");
        assertThatThrownBy(() -> consults.get(t2, r.id())).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.NOT_FOUND);
        assertThat(consults.list(t2, null, null, null, 200).items()).isEmpty();
        assertThatThrownBy(() -> consults.updateStatus(t2, r.id(), Status.CANCELED, null, null)).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.NOT_FOUND);
        assertThat(consults.get(t1, r.id()).status()).isEqualTo(Status.QUEUED);
        // a write forged for another tenant is rejected by RLS (WITH CHECK), not just hidden
        assertThatThrownBy(() -> tx.execute(t2, () -> app.update("insert into outpatient_clinical.remote_consult (tenant_id, id, patient_id, patient_name, requesting_clinician, priority, status, reason, requested_at, created_by) "
                + "values ('ten_rc1','forged','p','n','r','routine','queued','x', now(), 'u')"))).isInstanceOf(Exception.class);
    }

    @Test
    void databaseConstraintsAndNoDelete() {
        TenantContext c = ctx("ten_rc1", "clinician", "*");
        Patient p = reg(c, "fac_db", "Db");
        var r = consults.create(c, in(p.id(), Priority.ROUTINE), "k-5");
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update outpatient_clinical.remote_consult set status = 'bogus' where id = ?", r.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update outpatient_clinical.remote_consult set priority = 'critical' where id = ?", r.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update outpatient_clinical.remote_consult set duration_minutes = -1 where id = ?", r.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from outpatient_clinical.remote_consult where id = ?", r.id()))).isInstanceOf(Exception.class);   // no DELETE grant
        assertThat(count(c, "select count(*) from outpatient_clinical.remote_consult where id = ?", r.id())).isEqualTo(1);
    }

    @Test
    void escalatingAFollowUpQueuesAConsultAndMarksTheFollowUpContacted() {
        TenantContext c = ctx("ten_rc1", "clinician", "*");
        Patient p = reg(c, "fac_esc", "Escalate Me");
        var created = followUps.bulkAssign(c, new FollowUpService.BulkRequest(List.of(p.id()), LocalDate.parse("2026-12-01"), "BP review", "Nurse Ada", null, null)).get(0);
        // routine follow-up -> routine consult
        var e1 = consults.escalateFollowUp(c, created.id(), "Dr. Specialist", "https://meet.example/fu", "esc-1");
        assertThat(e1.consult().priority()).isEqualTo(Priority.ROUTINE);
        assertThat(e1.consult().reason()).isEqualTo("Follow-Up Review (2026-12-01): BP review");
        assertThat(e1.consult().requestingClinician()).isEqualTo("Nurse Ada");
        assertThat(e1.consult().consultationType()).isEqualTo(RemoteConsult.Type.VIDEO);
        assertThat(e1.consult().clinicNumber()).isEqualTo(p.clinicNumber());     // real clinic number, not the TypeScript "MC-FOLLOWUP" fallback
        assertThat(e1.consult().followUpId()).isEqualTo(created.id());
        assertThat(e1.followUp().status()).isEqualTo(FollowUp.Status.CONTACTED);
        assertThat(e1.followUp().lastContactedAt()).isNotNull();
        assertThat(e1.followUp().notes()).extracting(FollowUp.Note::text).contains("Scheduled remote specialist tele-consultation for BP review");
        // retry with the same key does not create a second consult
        assertThat(consults.escalateFollowUp(c, created.id(), "Dr. Specialist", "https://meet.example/fu", "esc-1").consult().id()).isEqualTo(e1.consult().id());
        // requires_visit -> urgent
        followUps.updateStatus(c, created.id(), FollowUp.Status.REQUIRES_VISIT, null);
        var e2 = consults.escalateFollowUp(c, created.id(), "Dr. Specialist", null, "esc-2");
        assertThat(e2.consult().priority()).isEqualTo(Priority.URGENT);
        assertThat(count(c, "select count(*) from outpatient_clinical.remote_consult where follow_up_id = ?", created.id())).isEqualTo(2);
        // consultant is required (no hard-coded specialist) and the follow-up must exist
        assertThatThrownBy(() -> consults.escalateFollowUp(c, created.id(), " ", null, "esc-3")).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> consults.escalateFollowUp(c, "nope", "Dr. X", null, "esc-4")).isInstanceOf(OutpatientException.class).extracting("kind").isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void httpContractFlagOffIs404AndErrorsAreProblems() throws Exception {
        TenantContextHolder.set(ctx("ten_rcoff", "clinician", "*"));
        mvc.perform(get("/api/v1/outpatient-clinical/remote-consults")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_rc1", "clinician", "*"));
        Patient p = reg(TenantContextHolder.require(), "fac_http", "Http Consult");
        String body = "{\"patientId\":\"" + p.id() + "\",\"priority\":\"urgent\",\"consultationType\":\"video\",\"reason\":\"Rash\",\"consultantName\":\"Dr. H\"}";
        mvc.perform(post("/api/v1/outpatient-clinical/remote-consults").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());   // Idempotency-Key required
        var res = mvc.perform(post("/api/v1/outpatient-clinical/remote-consults").header("Idempotency-Key", "h-1").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("queued")).andExpect(jsonPath("$.priority").value("urgent")).andReturn();
        String id = tools.jackson.databind.json.JsonMapper.builder().build().readTree(res.getResponse().getContentAsString()).get("id").asString();
        mvc.perform(post("/api/v1/outpatient-clinical/remote-consults/" + id + "/status").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"completed\",\"notes\":\"done\",\"durationMinutes\":5}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("completed")).andExpect(jsonPath("$.durationMinutes").value(5));
        mvc.perform(post("/api/v1/outpatient-clinical/remote-consults/" + id + "/status").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"weird\"}")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/outpatient-clinical/remote-consults").param("status", "completed")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(id));
        mvc.perform(get("/api/v1/outpatient-clinical/remote-consults/does-not-exist")).andExpect(status().isNotFound());
    }
}
