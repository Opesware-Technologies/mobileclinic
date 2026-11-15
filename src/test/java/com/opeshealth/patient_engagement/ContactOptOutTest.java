package com.opeshealth.patient_engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.patient_engagement.api.ContactOptOutsController;
import com.opeshealth.patient_engagement.api.EngagementProblemAdvice;
import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.application.EngagementService;
import com.opeshealth.patient_engagement.application.EngagementService.DispatchInput;
import com.opeshealth.patient_engagement.application.EngagementService.TemplateInput;
import com.opeshealth.patient_engagement.application.OptOutService;
import com.opeshealth.patient_engagement.domain.Engagement.Category;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import com.opeshealth.patient_engagement.infrastructure.JdbcEngagementRepository;
import com.opeshealth.patient_engagement.infrastructure.JdbcOptOutRepository;
import com.opeshealth.patient_engagement.infrastructure.OutboxEngagementEvents;
import com.opeshealth.patient_engagement.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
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

/** Contact opt-out register (module 48, BUILDING) on real PostgreSQL as the NOBYPASSRLS app role. */
class ContactOptOutTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static OptOutService optOuts;
    private static EngagementService engagement;
    private static MockMvc mvc;
    private static final Clock CLOCK = Clock.systemUTC();
    private static final List<String> AUDITED = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ContactOptOutTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE oo_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_o' || g, 'O' || g FROM generate_series(1, 5) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_o1','api.patient_engagement',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("oo_login", "postgres"), "oo_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        var dir = new PatientAccessPatientDirectory(patients);
        var events = new OutboxEngagementEvents(app);
        AuditRecorder rec = (ctx, fac, action, entity, details) -> AUDITED.add(action + "|" + entity);
        var repo = new JdbcOptOutRepository(app);
        optOuts = new OptOutService(tx, repo, dir, events, idem, CLOCK).withAudit(rec);
        engagement = new EngagementService(tx, new JdbcEngagementRepository(app), dir, events, idem, CLOCK).withOptOuts(repo);
        mvc = MockMvcBuilders.standaloneSetup(new ContactOptOutsController(optOuts, flags)).setControllerAdvice(new EngagementProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "admin", "f1"), "f1", new Patient(null, null, null, null, "Marie Ngono", 33, Patient.Gender.FEMALE, "+237600000111", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static EngagementException fail(Runnable r) {
        try { r.run(); } catch (EngagementException e) { return e; }
        throw new AssertionError("expected EngagementException");
    }

    @Test
    void recordIsIdempotentAuditedRevocableAndNeverDeleted() {
        var c = ctx("ten_o2", "clinician", "f1");
        var p = patient("ten_o2");
        var o = optOuts.record(c, p.id(), Channel.SMS, "  prefers calls ", "k1");
        assertThat(o.active()).isTrue();
        assertThat(o.reason()).isEqualTo("prefers calls");
        assertThat(optOuts.record(c, p.id(), Channel.SMS, "  prefers calls ", "k1").id()).isEqualTo(o.id());          // replay
        assertThat(optOuts.record(c, p.id(), Channel.SMS, null, "k2").id()).isEqualTo(o.id());                          // one active per patient+channel
        assertThat(fail(() -> optOuts.record(c, p.id(), Channel.EMAIL, null, "k1")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(AUDITED).contains("UPDATE_PATIENT|" + p.id());
        var r = optOuts.revoke(c, o.id());
        assertThat(r.active()).isFalse();
        assertThat(fail(() -> optOuts.revoke(c, o.id())).kind()).isEqualTo(Kind.INVALID);
        assertThat(optOuts.record(c, p.id(), Channel.SMS, null, "k3").id()).isNotEqualTo(o.id());                      // a new opt-out after revoking
        assertThat(optOuts.list(c, p.id(), true, null, 10).items()).hasSize(1);
        assertThat(optOuts.list(c, p.id(), null, null, 10).items()).hasSize(2);
        assertThat(tx.execute(c, () -> app.queryForObject("select count(*) from platform.outbox_events where event_type like 'patient_engagement.contact_optout.%'", Integer.class))).isEqualTo(3);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from patient_engagement.contact_optout"))).isInstanceOf(Exception.class);
    }

    @Test
    void rolesBeforeBodyTenantIsolationAndFacilityScope() {
        var p = patient("ten_o3");
        assertThat(fail(() -> optOuts.record(ctx("ten_o3", "patient", "f1"), null, null, null, "x")).kind()).isEqualTo(Kind.FORBIDDEN);   // role before body validation
        assertThat(fail(() -> optOuts.record(ctx("ten_o3", "clinician", "f1"), null, Channel.SMS, null, "x")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> optOuts.record(ctx("ten_o3", "clinician", "f2"), p.id(), Channel.SMS, null, "x")).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        var o = optOuts.record(ctx("ten_o3", "clinician", "f1"), p.id(), Channel.SMS, null, "k");
        assertThat(fail(() -> optOuts.get(ctx("ten_o4", "admin", "f1"), o.id())).kind()).isEqualTo(Kind.NOT_FOUND);                   // other tenant
        assertThat(optOuts.list(ctx("ten_o4", "admin", "f1"), null, null, null, 10).items()).isEmpty();
        assertThat(fail(() -> optOuts.get(ctx("ten_o3", "admin", "f2"), o.id())).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
    }

    @Test
    void dispatchRefusesAnOptedOutChannelUntilRevoked() {
        var admin = ctx("ten_o5", "admin", "f1");
        var p = patient("ten_o5");
        var t = engagement.registerTemplate(admin, new TemplateInput("TPL-1", Category.APPOINTMENTS, "N", "N", List.of(Channel.SMS, Channel.EMAIL), "S", "S", "Hello {{patientName}}", "Bonjour {{patientName}}", List.of("{{patientName}}"), true, true), "t");
        var o = optOuts.record(admin, p.id(), Channel.SMS, null, "k");
        assertThat(fail(() -> engagement.dispatch(admin, new DispatchInput(t.id(), p.id(), Channel.SMS, null, "Clinic"), "d1")).kind()).isEqualTo(Kind.INVALID);
        assertThat(engagement.dispatch(admin, new DispatchInput(t.id(), p.id(), Channel.EMAIL, null, "Clinic"), "d2")).isNotNull();   // other channel unaffected
        optOuts.revoke(admin, o.id());
        assertThat(engagement.dispatch(admin, new DispatchInput(t.id(), p.id(), Channel.SMS, null, "Clinic"), "d3")).isNotNull();
    }

    @Test
    void httpLayerIsFlagGatedAndRequiresAnIdempotencyKey() throws Exception {
        TenantContextHolder.set(ctx("ten_o2", "admin", "f1"));
        mvc.perform(get("/api/v1/patient-engagement/contact-opt-outs")).andExpect(status().isNotFound());           // flag OFF
        var p = patient("ten_o1");
        TenantContextHolder.set(ctx("ten_o1", "admin", "f1"));
        mvc.perform(post("/api/v1/patient-engagement/contact-opt-outs").contentType(MediaType.APPLICATION_JSON).content("{\"patientId\":\"" + p.id() + "\",\"channel\":\"sms\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/patient-engagement/contact-opt-outs").header("Idempotency-Key", "h1").contentType(MediaType.APPLICATION_JSON).content("{\"patientId\":\"" + p.id() + "\",\"channel\":\"sms\"}")).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/patient-engagement/contact-opt-outs")).andExpect(status().isOk());
        TenantContextHolder.set(ctx("ten_o1", "patient", "f1"));
        mvc.perform(get("/api/v1/patient-engagement/contact-opt-outs")).andExpect(status().isForbidden());
    }
}
