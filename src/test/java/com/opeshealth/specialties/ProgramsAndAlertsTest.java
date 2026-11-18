package com.opeshealth.specialties;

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
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.public_health.api.PublicHealthAlertsController;
import com.opeshealth.public_health.api.PublicHealthProblemAdvice;
import com.opeshealth.public_health.application.AlertService;
import com.opeshealth.public_health.application.PublicHealthException;
import com.opeshealth.public_health.domain.Alert;
import com.opeshealth.public_health.infrastructure.JdbcPublicHealthRepository;
import com.opeshealth.public_health.infrastructure.OutboxPublicHealthEvents;
import com.opeshealth.specialties.api.HivProgramRecordsController;
import com.opeshealth.specialties.api.PregnancyRecordsController;
import com.opeshealth.specialties.api.SpecialtiesProblemAdvice;
import com.opeshealth.specialties.application.ProgramsService;
import com.opeshealth.specialties.application.ProgramsService.HivInput;
import com.opeshealth.specialties.application.ProgramsService.PregnancyInput;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.domain.Programs.*;
import com.opeshealth.specialties.infrastructure.JdbcSpecialtiesRepository;
import com.opeshealth.specialties.infrastructure.OutboxSpecialtiesEvents;
import com.opeshealth.specialties.infrastructure.PatientAccessPatientDirectory;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Programme enrolments and advisories on real PostgreSQL as the NOBYPASSRLS app role: services (RLS read+write, roles, idempotency, confidentiality) and the HTTP layer. */
class ProgramsAndAlertsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static ProgramsService programs;
    private static AlertService alerts;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ProgramsAndAlertsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sp_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_p' || g, 'P' || g FROM generate_series(1, 10) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_p9','api.specialties',true),('ten_p9','api.public_health',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sp_login", "postgres"), "sp_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        var idem = new JdbcIdempotencyKeys(app);
        programs = new ProgramsService(tx, new JdbcSpecialtiesRepository(app), new PatientAccessPatientDirectory(patients), new OutboxSpecialtiesEvents(app), idem, CLOCK);
        alerts = new AlertService(tx, new JdbcPublicHealthRepository(app), new OutboxPublicHealthEvents(app), idem, CLOCK);
        mvc = MockMvcBuilders.standaloneSetup(new PregnancyRecordsController(programs, flags, new com.opeshealth.platform.application.SensitiveReadAudit(tx, app, idem, CLOCK)), new HivProgramRecordsController(programs, flags, new com.opeshealth.platform.application.SensitiveReadAudit(tx, app, idem, CLOCK)), new PublicHealthAlertsController(alerts, flags))
                .setControllerAdvice(new SpecialtiesProblemAdvice(), new PublicHealthProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    private static Patient patient(String tenant) {
        return patients.register(ctx(tenant, "admin", "f1"), "f1", new Patient(null, null, null, null, "Programme Patient", 28, Patient.Gender.FEMALE, "+237600000095", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static int count(TenantContext c, String sql) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class)); }

    private static void as(String tenant, String role, String... fac) { TenantContextHolder.set(ctx(tenant, role, fac)); }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    @Test
    void pregnancyEnrolmentIsIdempotentValidatedAndEventIsEmitted() {
        var c = ctx("ten_p1", "clinician", "f1");
        var p = patient("ten_p1");
        var in = new PregnancyInput(p.id(), LocalDate.now().plusMonths(6), 2, 1, null, List.of("anaemia", " ", "previous c-section"));
        var a = programs.enrollPregnancy(c, in, "k1");
        assertThat(a.status()).isEqualTo(PregnancyStatus.ACTIVE);
        assertThat(a.riskFactors()).containsExactly("anaemia", "previous c-section");
        assertThat(programs.enrollPregnancy(c, in, "k1").id()).isEqualTo(a.id());
        // D521: replay by a clinician without f1 is refused (helper-based facility check)
        assertThatThrownBy(() -> programs.enrollPregnancy(ctx("ten_p1", "clinician", "f2"), in, "k1")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(count(c, "select count(*) from specialties.pregnancy_record")).isEqualTo(1);
        assertThat(count(c, "select count(*) from platform.outbox_events where event_type = 'specialties.pregnancy.enrolled'")).isEqualTo(1);
        assertThatThrownBy(() -> programs.enrollPregnancy(c, new PregnancyInput(p.id(), LocalDate.now(), 1, 0, null, null), "k1")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThatThrownBy(() -> programs.enrollPregnancy(c, new PregnancyInput(p.id(), null, 1, 0, null, null), "k2")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> programs.enrollPregnancy(c, new PregnancyInput(p.id(), LocalDate.now(), -1, 0, null, null), "k3")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> programs.enrollPregnancy(c, new PregnancyInput("ghost", LocalDate.now(), 1, 0, null, null), "k4")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void hivRecordsAreConfidentialRoleScopedAndTheEventCarriesIdsOnly() {
        var clin = ctx("ten_p2", "clinician", "f1");
        var p = patient("ten_p2");
        var h = programs.enrollHiv(clin, new HivInput(p.id(), LocalDate.now(), null, "TDF/3TC/DTG", 1200L, 350L, null), "k1");
        assertThat(h.status()).isEqualTo(HivStatus.ACTIVE);
        assertThat(h.latestViralLoad()).isEqualTo(1200L);
        assertThat(programs.getHiv(clin, h.id()).regimen()).isEqualTo("TDF/3TC/DTG");
        String payload = tx.execute(clin, () -> app.queryForObject("select payload::text from platform.outbox_events where event_type = 'specialties.hiv_program.enrolled'", String.class));
        assertThat(payload).doesNotContain("TDF").doesNotContain("1200").doesNotContain("status");
        assertThatThrownBy(() -> programs.getHiv(ctx("ten_p2", "saas_admin", "f1"), h.id())).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.FORBIDDEN);   // platform staff excluded
        assertThatThrownBy(() -> programs.enrollHiv(ctx("ten_p2", "admin", "f1"), new HivInput(p.id(), LocalDate.now(), null, "x", null, null, null), "k2")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThatThrownBy(() -> programs.enrollHiv(clin, new HivInput(p.id(), LocalDate.now(), null, " ", null, null, null), "k3")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.INVALID);
        assertThatThrownBy(() -> programs.enrollHiv(clin, new HivInput(p.id(), LocalDate.now(), null, "x", -1L, null, null), "k4")).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.INVALID);
    }

    @Test
    void tenantIsolationFacilityScopeAndAppendOnly() {
        var c = ctx("ten_p3", "clinician", "f1");
        var p = patient("ten_p3");
        var h = programs.enrollHiv(c, new HivInput(p.id(), LocalDate.now(), null, "R", null, null, null), "k");
        var other = ctx("ten_p4", "clinician", "f1");
        assertThat(programs.hivRecords(other, null, null, null, 10).items()).isEmpty();
        assertThatThrownBy(() -> programs.getHiv(other, h.id())).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.NOT_FOUND);
        var f2 = ctx("ten_p3", "clinician", "f2");
        assertThat(programs.hivRecords(f2, null, null, null, 10).items()).isEmpty();
        assertThatThrownBy(() -> programs.getHiv(f2, h.id())).extracting(e -> ((SpecialtiesException) e).kind()).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into specialties.hiv_program_record (tenant_id, id, patient_id, enrollment_date, regimen, status, enrolled_by_actor, enrolled_at) values ('ten_p3','x','p',now(),'r','active','a',now())"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update specialties.hiv_program_record set regimen = 'changed'"))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from specialties.pregnancy_record"))).isInstanceOf(Exception.class);
    }

    @Test
    void alertsPublishListFilterAndPage() {
        var admin = ctx("ten_p5", "admin", "f1");
        for (int i = 0; i < 3; i++) alerts.publish(admin, new AlertService.AlertInput("Cholera " + i, Alert.Category.EPIDEMIC, i == 0 ? Alert.Severity.CRITICAL : Alert.Severity.LOW, "desc", i == 0 ? "Littoral" : null, null, null), "a" + i);
        alerts.publish(admin, new AlertService.AlertInput("Polio drive", Alert.Category.VACCINATION, Alert.Severity.MEDIUM, "desc", null, "vaccinate", "f1"), "a9");
        assertThat(alerts.list(admin, Alert.Category.EPIDEMIC, null, null, null, 10).items()).hasSize(3);
        assertThat(alerts.list(admin, null, Alert.Severity.CRITICAL, null, null, 10).items()).singleElement().satisfies(a -> assertThat(a.region()).isEqualTo("Littoral"));
        var p1 = alerts.list(admin, null, null, null, null, 3);
        assertThat(p1.nextCursor()).isNotNull();
        assertThat(alerts.list(admin, null, null, null, p1.nextCursor(), 3).items()).hasSize(1);
        assertThat(alerts.publish(admin, new AlertService.AlertInput("Cholera 0", Alert.Category.EPIDEMIC, Alert.Severity.CRITICAL, "desc", "Littoral", null, null), "a0").title()).isEqualTo("Cholera 0");   // idempotent replay
        assertThat(count(admin, "select count(*) from public_health.alert")).isEqualTo(4);
        assertThatThrownBy(() -> alerts.publish(ctx("ten_p5", "clinician", "f1"), new AlertService.AlertInput("x", Alert.Category.EPIDEMIC, Alert.Severity.LOW, "d", null, null, null), "z")).extracting(e -> ((PublicHealthException) e).kind()).isEqualTo(PublicHealthException.Kind.FORBIDDEN);
        assertThatThrownBy(() -> alerts.publish(admin, new AlertService.AlertInput(" ", Alert.Category.EPIDEMIC, Alert.Severity.LOW, "d", null, null, null), "z2")).extracting(e -> ((PublicHealthException) e).kind()).isEqualTo(PublicHealthException.Kind.INVALID);
        assertThat(alerts.list(ctx("ten_p6", "admin", "f1"), null, null, null, null, 10).items()).isEmpty();                                   // tenant isolation
        // a facility-scoped advisory is invisible outside its facility; tenant-wide ones stay visible
        assertThat(alerts.list(ctx("ten_p5", "clinician", "f2"), null, null, null, null, 10).items()).hasSize(3);
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("update public_health.alert set title = 'x'"))).isInstanceOf(Exception.class);
    }

    @Test
    void httpLayerBindsDatesEnumsAndEnforcesFlagKeysAndRoles() throws Exception {
        var p = patient("ten_p9");
        as("ten_p9", "clinician", "*");
        send("/api/v1/specialties/pregnancy-records", "{\"patientId\":\"" + p.id() + "\",\"expectedDeliveryDate\":\"2031-05-01\",\"gravidity\":1,\"parity\":0}", null).andExpect(status().isBadRequest());
        JsonNode pr = body(send("/api/v1/specialties/pregnancy-records", "{\"patientId\":\"" + p.id() + "\",\"expectedDeliveryDate\":\"2031-05-01\",\"gravidity\":1,\"parity\":0,\"riskFactors\":[\"x\"]}", "h1").andExpect(status().isCreated()));
        assertThat(pr.get("expectedDeliveryDate").asString()).isEqualTo("2031-05-01");
        send("/api/v1/specialties/pregnancy-records", "{\"patientId\":\"" + p.id() + "\",\"expectedDeliveryDate\":\"soon\",\"gravidity\":1,\"parity\":0}", "h2").andExpect(status().isBadRequest());
        JsonNode hv = body(send("/api/v1/specialties/hiv-program-records", "{\"patientId\":\"" + p.id() + "\",\"enrollmentDate\":\"2030-01-01\",\"regimen\":\"R\",\"latestCd4\":400}", "h3").andExpect(status().isCreated()));
        assertThat(hv.get("latestCd4").asLong()).isEqualTo(400);
        mvc.perform(get("/api/v1/specialties/hiv-program-records/" + hv.get("id").asString())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/specialties/hiv-program-records").param("status", "bogus")).andExpect(status().isBadRequest());
        as("ten_p9", "admin", "*");
        JsonNode al = body(send("/api/v1/public-health/public-health-alerts", "{\"title\":\"Measles\",\"category\":\"epidemic\",\"severity\":\"high\",\"description\":\"outbreak\",\"region\":\"North\"}", "h4").andExpect(status().isCreated()));
        assertThat(al.get("publishedDate").asString()).isNotBlank();
        assertThat(body(mvc.perform(get("/api/v1/public-health/public-health-alerts").param("severity", "high")).andExpect(status().isOk())).get("items")).hasSize(1);
        send("/api/v1/public-health/public-health-alerts", "{\"title\":\"x\",\"category\":\"nonsense\",\"severity\":\"high\",\"description\":\"d\"}", "h5").andExpect(status().isBadRequest());
        as("ten_p9", "clinician", "*");
        send("/api/v1/public-health/public-health-alerts", "{\"title\":\"x\",\"category\":\"epidemic\",\"severity\":\"high\",\"description\":\"d\"}", "h6").andExpect(status().isForbidden());
        as("ten_p1", "clinician", "*");
        mvc.perform(get("/api/v1/specialties/pregnancy-records")).andExpect(status().isNotFound());                                           // flag off
        mvc.perform(get("/api/v1/public-health/public-health-alerts")).andExpect(status().isNotFound());
    }
}
