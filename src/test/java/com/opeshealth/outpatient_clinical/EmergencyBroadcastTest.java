package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.outpatient_clinical.api.emergency.EmergencyBroadcastsController;
import com.opeshealth.outpatient_clinical.application.emergency.BroadcastService;
import com.opeshealth.outpatient_clinical.domain.emergency.Broadcast.*;
import com.opeshealth.outpatient_clinical.infrastructure.emergency.JdbcBroadcastRepository;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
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

/** Module 20 emergency broadcast on real PostgreSQL as the NOBYPASSRLS app role: RLS read/write isolation, idempotency, roles, workflow, flag gate. */
class EmergencyBroadcastTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
        private static MockMvc mvc;
    private static BroadcastService svc;
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(EmergencyBroadcastTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE eb_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_eb1','I1'),('ten_eb2','I2'),('ten_eb3','I3')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_eb1','api.emergency',true),('ten_eb2','api.emergency',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("eb_login", "postgres"), "eb_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
                svc = new BroadcastService(tx, new JdbcBroadcastRepository(app), new PatientAccessPatientDirectory(patients), new OutboxOutpatientEvents(app), idem, CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new EmergencyBroadcastsController(svc, flags))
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


    private static BroadcastService.TriggerInput trig(String patientId) { return new BroadcastService.TriggerInput("f1", Code.CODE_BLUE, "Synthetic code", "Synthetic bay", null, patientId, "synthetic note"); }

    @Test
    void lifecycleTemplateSnapshotAcknowledgementsChecklistAndStandDown() {
        var admin = ctx("ten_eb1", "admin", "f1");
        var nurse = ctx("ten_eb1", "triage_nurse", "f1");
        var doc = ctx("ten_eb1", "clinician", "f1");
        var p = patient("ten_eb1");
        assertThat(svc.templates(admin)).isEmpty();                                             // nothing ships
        assertThat(fail(() -> svc.putTemplate(nurse, Code.CODE_BLUE, null, List.of("a")))).isEqualTo(Kind.FORBIDDEN);
        svc.putTemplate(admin, Code.CODE_BLUE, null, List.of("Synthetic step one", "Synthetic step two"));
        assertThat(fail(() -> svc.putTemplate(admin, Code.CODE_BLUE, null, List.of("x")))).isEqualTo(Kind.VERSION_CONFLICT);
        var d = svc.trigger(nurse, trig(p.id()), "eb-k1");
        assertThat(d.header().status()).isEqualTo(Status.ACTIVE);
        assertThat(d.acknowledgements()).hasSize(1);                                             // initiator is the first acknowledgement
        assertThat(d.checklist()).extracting(Item::label).containsExactly("Synthetic step one", "Synthetic step two");
        assertThat(svc.trigger(nurse, trig(p.id()), "eb-k1").header().id()).isEqualTo(d.header().id());
        svc.putTemplate(admin, Code.CODE_BLUE, 1L, List.of("changed later"));                    // later template edits never rewrite a started broadcast
        assertThat(svc.get(doc, d.header().id()).checklist()).hasSize(2);
        assertThat(svc.acknowledge(nurse, d.header().id()).acknowledgements()).hasSize(1);        // same actor: no duplicate, still active
        var a = svc.acknowledge(doc, d.header().id());
        assertThat(a.acknowledgements()).hasSize(2);
        assertThat(a.header().status()).isEqualTo(Status.ACKNOWLEDGED);
        assertThat(svc.setChecklistItem(doc, d.header().id(), "chk-0", true).checklist().get(0).checkedBy()).isEqualTo("u-clinician-ten_eb1");
        assertThat(svc.setChecklistItem(doc, d.header().id(), "chk-0", true).checklist().get(0).checked()).isTrue();   // set, not toggle
        assertThat(fail(() -> svc.setChecklistItem(doc, d.header().id(), "nope", true))).isEqualTo(Kind.NOT_FOUND);
        long v = svc.get(doc, d.header().id()).header().version();
        assertThat(fail(() -> svc.standDown(nurse, d.header().id(), v))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.standDown(doc, d.header().id(), v + 5))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(svc.standDown(doc, d.header().id(), v).header().status()).isEqualTo(Status.RESOLVED);
        assertThat(fail(() -> svc.acknowledge(doc, d.header().id()))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> svc.standDown(doc, d.header().id(), v + 1))).isEqualTo(Kind.STATE_CONFLICT);
        String payload = tx.execute(doc, () -> app.queryForObject("select string_agg(payload::text, ' ') from platform.outbox_events where aggregate_id = ?", String.class, d.header().id()));
        assertThat(payload).doesNotContain("synthetic note").doesNotContain("Synthetic Inbox Patient");
    }

    @Test
    void validationFacilityAndRlsIsolation() {
        var nurse = ctx("ten_eb1", "triage_nurse", "f1");
        var p = patient("ten_eb1");
        var d = svc.trigger(nurse, trig(null), "eb-k2");
        assertThat(fail(() -> svc.trigger(nurse, new BroadcastService.TriggerInput("f1", null, "t", "l", null, null, null), "eb-k3"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.trigger(nurse, trig(null), null))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.trigger(nurse, trig("ghost"), "eb-k4"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.trigger(ctx("ten_eb1", "triage_nurse", "f2"), trig(p.id()), "eb-k5"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> svc.trigger(ctx("ten_eb1", "cashier", "f1"), trig(null), "eb-k6"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.get(ctx("ten_eb1", "clinician", "f2"), d.header().id()))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        var other = ctx("ten_eb2", "clinician", "*");
        assertThat(fail(() -> svc.get(other, d.header().id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(other, null, null, 10).items()).isEmpty();
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into outpatient_clinical.emergency_broadcast (tenant_id, id, facility_id, code_type, title, location, status, initiated_by, initiated_role, initiated_at, updated_at) values ('ten_eb1','x','f1','code_red','t','l','active','a','r',now(),now())"))).isInstanceOf(Exception.class);
        assertThat(tx.execute(other, () -> app.update("update outpatient_clinical.emergency_broadcast set title = 'hijack'"))).isZero();
        assertThatThrownBy(() -> tx.execute(nurse, () -> app.update("delete from outpatient_clinical.emergency_broadcast"))).isInstanceOf(Exception.class);
    }

    @Test
    void httpGateFlagThenRoleThenBody() throws Exception {
        String base = "/api/v1/outpatient-clinical/emergency-broadcasts";
        TenantContextHolder.set(ctx("ten_eb3", "triage_nurse", "*"));
        mvc.perform(get(base)).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_eb1", "cashier", "*"));
        mvc.perform(post(base).contentType(MediaType.APPLICATION_JSON).content("{\"code\":42}")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_eb1", "triage_nurse", "*"));
        mvc.perform(post(base).contentType(MediaType.APPLICATION_JSON).content("{\"facilityId\":\"f1\",\"code\":\"code_red\",\"title\":\"t\",\"location\":\"l\"}")).andExpect(status().isBadRequest());   // no Idempotency-Key
        mvc.perform(post(base).header("Idempotency-Key", "eb-h1").contentType(MediaType.APPLICATION_JSON).content("{\"facilityId\":\"f1\",\"code\":\"nope\",\"title\":\"t\",\"location\":\"l\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(base).header("Idempotency-Key", "eb-h2").contentType(MediaType.APPLICATION_JSON).content("{\"facilityId\":\"f1\",\"code\":\"code_red\",\"title\":\"t\",\"location\":\"l\"}")).andExpect(status().isCreated());
    }
}
