package com.opeshealth.diagnostics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.diagnostics.api.DiagnosticsProblemAdvice;
import com.opeshealth.diagnostics.api.LabOrdersController;
import com.opeshealth.diagnostics.api.RadiologyStudiesController;
import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.diagnostics.application.RadiologyService;
import com.opeshealth.diagnostics.infrastructure.JdbcDiagnosticsRepository;
import com.opeshealth.diagnostics.infrastructure.OutboxDiagnosticsEvents;
import com.opeshealth.diagnostics.infrastructure.PatientAccessPatientDirectory;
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

/** HTTP-level test of the diagnostics API: JSON binding, headers, flag gate, RFC 9457 errors, on real PostgreSQL as the app role. */
class DiagnosticsApiTest {
    private static EmbeddedPostgres pg;
    private static MockMvc mvc;
    private static PatientService patients;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String B = "/api/v1/diagnostics";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(DiagnosticsApiTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE da_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_da','DA'),('ten_off','Off')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_da','api.diagnostics',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("da_login", "postgres"), "da_login", "x");
        var app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        Clock clock = Clock.systemUTC();
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(clock), clock);
        var repo = new JdbcDiagnosticsRepository(app);
        var dir = new PatientAccessPatientDirectory(patients);
        var events = new OutboxDiagnosticsEvents(app);
        var idem = new JdbcIdempotencyKeys(app);
        mvc = MockMvcBuilders.standaloneSetup(new LabOrdersController(new LabService(tx, repo, dir, events, idem, clock, 81), flags),
                        new RadiologyStudiesController(new RadiologyService(tx, repo, dir, events, idem, clock, 41), flags))
                .setControllerAdvice(new DiagnosticsProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static void as(String tenant, String role, String... fac) { TenantContextHolder.set(new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false)); }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    private static String patientId() {
        as("ten_da", "admin", "*");
        Patient p = patients.register(TenantContextHolder.require(), "fac_da", new Patient(null, null, null, null, "Http Patient", 40, Patient.Gender.MALE, "+237600000050", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
        return p.id();
    }

    private static String lab(String pid) {
        return "{\"patientId\":\"" + pid + "\",\"testCategory\":\"hematology\",\"testName\":\"FBC\",\"specimenType\":\"blood\",\"urgency\":\"urgent\"}";
    }

    @Test
    void labLifecycleOverHttp() throws Exception {
        String pid = patientId();
        as("ten_da", "clinician", "*");
        JsonNode o = body(send(B + "/lab-orders", lab(pid), "h1").andExpect(status().isCreated()));
        assertThat(o.get("accessionNumber").asString()).startsWith("ACC-");
        assertThat(o.get("status").asString()).isEqualTo("pending");
        String id = o.get("id").asString();
        send(B + "/lab-orders/" + id + "/specimen", "{\"specimenStatus\":\"collected\",\"note\":\"ok\"}", null).andExpect(status().isOk());
        JsonNode done = body(send(B + "/lab-orders/" + id + "/results",
                "{\"results\":[{\"parameter\":\"Hb\",\"value\":\"5\",\"unit\":\"g/dL\",\"referenceRange\":\"12-16\",\"flag\":\"critical\"}],\"interpretation\":\"severe\"}", null).andExpect(status().isOk()));
        assertThat(done.get("status").asString()).isEqualTo("completed");
        assertThat(done.get("hasCriticalResult").asBoolean()).isTrue();
        mvc.perform(get(B + "/lab-orders/" + id)).andExpect(status().isOk());
        JsonNode page = body(mvc.perform(get(B + "/lab-orders").param("patientId", pid).param("limit", "1")).andExpect(status().isOk()));
        assertThat(page.get("items")).hasSize(1);
    }

    @Test
    void missingIdempotencyKeyInvalidEnumAndDuplicateResultsAreProblems() throws Exception {
        String pid = patientId();
        as("ten_da", "clinician", "*");
        send(B + "/lab-orders", lab(pid), null).andExpect(status().isBadRequest());
        send(B + "/lab-orders", lab(pid).replace("urgent", "whenever"), "k-bad").andExpect(status().isBadRequest());
        String id = body(send(B + "/lab-orders", lab(pid), "k-ok")).get("id").asString();
        send(B + "/lab-orders/" + id + "/results", "{\"results\":[]}", null).andExpect(status().isBadRequest());
        send(B + "/lab-orders/" + id + "/results", "{\"results\":[{\"parameter\":\"Hb\",\"value\":\"13\",\"unit\":\"g/dL\",\"referenceRange\":\"12-16\"}]}", null).andExpect(status().isOk());
        send(B + "/lab-orders/" + id + "/results", "{\"results\":[{\"parameter\":\"Hb\",\"value\":\"13\",\"unit\":\"g/dL\",\"referenceRange\":\"12-16\"}]}", null).andExpect(status().isBadRequest());
        mvc.perform(get(B + "/lab-orders/nope")).andExpect(status().isNotFound());
    }

    @Test
    void flagOffReturns404AndWrongRoleReturns403() throws Exception {
        as("ten_off", "clinician", "*");
        mvc.perform(get(B + "/lab-orders")).andExpect(status().isNotFound());
        as("ten_da", "admin", "*");
        send(B + "/lab-orders", lab("whatever"), "k").andExpect(status().isForbidden());
    }

    @Test
    void radiologyOverHttp() throws Exception {
        String pid = patientId();
        as("ten_da", "clinician", "*");
        JsonNode s = body(send(B + "/radiology-studies", "{\"patientId\":\"" + pid + "\",\"studyType\":\"xray\",\"bodyPart\":\"chest\"}", "r1").andExpect(status().isCreated()));
        assertThat(s.get("studyNumber").asString()).startsWith("RAD-");
        JsonNode done = body(send(B + "/radiology-studies/" + s.get("id").asString() + "/complete", "{\"findings\":\"clear\",\"interpretation\":\"normal\"}", null).andExpect(status().isOk()));
        assertThat(done.get("status").asString()).isEqualTo("completed");
    }
}
