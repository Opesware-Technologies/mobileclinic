package com.opeshealth.patient_access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.patient_access.api.DuplicatesController;
import com.opeshealth.patient_access.api.PatientAccessProblemAdvice;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.DuplicateService;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcDuplicateRepository;
import com.opeshealth.patient_access.infrastructure.JdbcIdempotencyStore;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** HTTP contract of duplicate detection and merge requests: flag gate (default OFF = 404), roles, headers, Problem details, no merge endpoint. */
class DuplicatesApiTest {
    private static EmbeddedPostgres pg;
    private static MockMvc mvc;
    private static String a, b;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(DuplicatesApiTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE dupapi_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_da','DA'),('ten_doff','Off')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_da','api.patient_access',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("dupapi_login", "postgres"), "dupapi_login", "x");
        var app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var idem = new JdbcIdempotencyStore(app);
        var pr = new JdbcPatientRepository(app);
        var patients = new PatientService(tx, pr, new OutboxPatientEvents(app), ClinicNumberFormat.legacy(Clock.systemUTC()), Clock.systemUTC(), idem);
        var svc = new DuplicateService(tx, new JdbcDuplicateRepository(app), pr, idem, Clock.systemUTC());
        mvc = MockMvcBuilders.standaloneSetup(new DuplicatesController(svc, flags)).setControllerAdvice(new PatientAccessProblemAdvice()).build();
        var setup = new TenantContext("ten_da", Set.of("*"), "setup", Set.of("admin"), false);
        a = patients.register(setup, "fac_a", new Patient(null, "fac_a", null, "INS-7", "A", 30, Patient.Gender.MALE, "+237611", "V", null, null, null, null, List.of(), List.of(), null, null, 0)).id();
        b = patients.register(setup, "fac_a", new Patient(null, "fac_a", null, "INS-7", "B", 31, Patient.Gender.MALE, "+237622", "V", null, null, null, null, List.of(), List.of(), null, null, 0)).id();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static void as(String tenant, String actor, String role) {
        TenantContextHolder.set(new TenantContext(tenant, Set.of("*"), actor, Set.of(role), false));
    }

    @Test
    void flagOffIs404ForEveryRoute() throws Exception {
        as("ten_doff", "u", "admin");
        mvc.perform(get("/api/v1/patient-access/duplicate-candidates")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/patient-access/merge-requests")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/patient-access/merge-requests").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "k")
                .content("{\"patientIdA\":\"x\",\"patientIdB\":\"y\",\"reason\":\"r\"}")).andExpect(status().isNotFound());
    }

    @Test
    void endToEndRequestAndDecisionOverHttp() throws Exception {
        as("ten_da", "clin-h", "clinician");
        mvc.perform(get("/api/v1/patient-access/duplicate-candidates")).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].matchedFields[0]").value("nationalHealthId"));
        String body = "{\"patientIdA\":\"" + a + "\",\"patientIdB\":\"" + b + "\",\"reason\":\"same INS\"}";
        mvc.perform(post("/api/v1/patient-access/merge-requests").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());   // key required
        var res = mvc.perform(post("/api/v1/patient-access/merge-requests").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "h-1").content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("pending_review")).andReturn();
        JsonNode created = JSON.readTree(res.getResponse().getContentAsString());
        String id = created.get("id").asString();
        mvc.perform(post("/api/v1/patient-access/merge-requests").contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", "h-1").content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        String decision = "{\"decision\":\"approved\",\"note\":\"ok\"}";
        mvc.perform(post("/api/v1/patient-access/merge-requests/" + id + "/decision").contentType(MediaType.APPLICATION_JSON).content(decision)).andExpect(status().isForbidden());   // clinician
        as("ten_da", "adm-h", "admin");
        mvc.perform(post("/api/v1/patient-access/merge-requests/" + id + "/decision").contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"maybe\",\"note\":\"x\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/patient-access/merge-requests/" + id + "/decision").contentType(MediaType.APPLICATION_JSON).content(decision))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("approved"));
        mvc.perform(get("/api/v1/patient-access/merge-requests/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.decidedBy").value("adm-h"));
        // there is no endpoint that merges
        assertThat(mvc.perform(post("/api/v1/patient-access/merge-requests/" + id + "/execute").contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().getResponse().getStatus()).isIn(404, 405);
        as("ten_da", "nurse-h", "nurse");
        mvc.perform(get("/api/v1/patient-access/duplicate-candidates")).andExpect(status().isForbidden());
    }
}
