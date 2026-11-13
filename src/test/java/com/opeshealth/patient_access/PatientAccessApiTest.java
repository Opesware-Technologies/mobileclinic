package com.opeshealth.patient_access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.opeshealth.patient_access.api.InsurancePoliciesController;
import com.opeshealth.patient_access.api.MigrationController;
import com.opeshealth.patient_access.api.NumberingController;
import com.opeshealth.patient_access.api.PatientAccessProblemAdvice;
import com.opeshealth.patient_access.api.PatientsController;
import com.opeshealth.patient_access.application.IdempotencyStore;
import com.opeshealth.patient_access.application.InsuranceService;
import com.opeshealth.patient_access.application.InsurerEligibilityPort;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.infrastructure.JdbcIdempotencyStore;
import com.opeshealth.patient_access.infrastructure.JdbcInsuranceRepository;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** HTTP-level test of the patient_access API: JSON binding, headers, flag gate, RFC 9457 errors, on real PostgreSQL as the app role. */
class PatientAccessApiTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static MockMvc mvc;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PatientAccessApiTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE api_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_api','API'),('ten_off','Flag off')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_api','api.patient_access',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("api_login", "postgres"), "api_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        IdempotencyStore idem = new JdbcIdempotencyStore(app);
        var events = new OutboxPatientEvents(app);
        var patientRepo = new JdbcPatientRepository(app);
        var patients = new PatientService(tx, patientRepo, events, com.opeshealth.patient_access.application.ClinicNumberFormat.legacy(Clock.systemUTC()), Clock.systemUTC(), idem);
        var insurance = new InsuranceService(tx, new JdbcInsuranceRepository(app), patientRepo, InsurerEligibilityPort.unconfigured(), events, Clock.systemUTC(), idem);
        mvc = MockMvcBuilders.standaloneSetup(new PatientsController(patients, flags), new NumberingController(patients, flags), new InsurancePoliciesController(insurance, flags),
                new MigrationController(new com.opeshealth.patient_access.application.MigrationService(tx, patientRepo, new JdbcInsuranceRepository(app), events, Clock.systemUTC()), flags))
                .setControllerAdvice(new PatientAccessProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static void as(String tenant, String role, String... facilities) {
        TenantContextHolder.set(new TenantContext(tenant, Set.of(facilities), "user-" + role, Set.of(role), false));
    }

    private static final String PATIENT = """
            {"facilityId":"fac_api","fullName":"Api Patient","age":34,"gender":"female","phone":"+237600000099","village":"Village A",
             "knownAllergies":["penicillin"],"chronicConditions":["asthma"],"preferredLanguage":"fr","coordinates":{"lat":4.05,"lng":9.7}}""";

    private static ResultActions send(String url, String body, String idemKey) throws Exception {
        var r = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (idemKey != null) r.header("Idempotency-Key", idemKey);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    @Test
    void apiIsOffForTenantsWithoutTheFlagAndReturnsProblemDetails() throws Exception {
        as("ten_off", "admin", "*");
        send("/api/v1/patient-access/patients", PATIENT, "k-off").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("NOT_FOUND")).andExpect(jsonPath("$.status").value(404));
        mvc.perform(get("/api/v1/patient-access/patients")).andExpect(status().isNotFound());
    }

    @Test
    void noVerifiedTenantContextMeansNoAccess() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> mvc.perform(get("/api/v1/patient-access/patients")))
                .hasRootCauseInstanceOf(com.opeshealth.platform.application.TenantContextMissingException.class);
    }

    @Test
    void registerNeedsIdempotencyKeyAndRetriesReturnTheSamePatient() throws Exception {
        as("ten_api", "clinician", "*");
        send("/api/v1/patient-access/patients", PATIENT, null).andExpect(status().isBadRequest());
        JsonNode first = body(send("/api/v1/patient-access/patients", PATIENT, "k-1").andExpect(status().isCreated()));
        assertThat(first.get("clinicNumber").asString()).matches("MC-\\d{4}-0\\d+");
        assertThat(first.get("gender").asString()).isEqualTo("female");
        assertThat(first.get("knownAllergies").get(0).asString()).isEqualTo("penicillin");
        assertThat(first.get("version").asLong()).isEqualTo(1);
        JsonNode retry = body(send("/api/v1/patient-access/patients", PATIENT, "k-1").andExpect(status().isCreated()));
        assertThat(retry.get("id").asString()).isEqualTo(first.get("id").asString());
        send("/api/v1/patient-access/patients", PATIENT.replace("Api Patient", "Different"), "k-1").andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("IDEMPOTENCY_CONFLICT"));
        assertThat(app.queryForObject("select count(*) from platform.idempotency_keys", Integer.class)).as("no tenant bound").isZero();
        assertThat(body(mvc.perform(get("/api/v1/patient-access/patients").param("q", "Api Patient"))).get("items")).hasSize(1);
    }

    @Test
    void validationErrorsAreBadRequestsNotServerErrors() throws Exception {
        as("ten_api", "clinician", "*");
        for (String bad : new String[] {
                PATIENT.replace("\"female\"", "\"robot\""), PATIENT.replace("\"age\":34", "\"age\":200"), PATIENT.replace("\"fullName\":\"Api Patient\"", "\"fullName\":\" \""),
                PATIENT.replace("\"age\":34,", ""), PATIENT.replace("\"lat\":4.05", "\"lat\":99"), PATIENT.replace("\"preferredLanguage\":\"fr\"", "\"preferredLanguage\":\"xx\"")}) {
            send("/api/v1/patient-access/patients", bad, "k-bad-" + bad.hashCode()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.title").value("INVALID"));
        }
    }

    @Test
    void getUpdateIfMatchAndArchive() throws Exception {
        as("ten_api", "admin", "*");
        JsonNode p = body(send("/api/v1/patient-access/patients", PATIENT.replace("Api Patient", "Update Me"), "k-upd"));
        String id = p.get("id").asString();
        mvc.perform(get("/api/v1/patient-access/patients/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.fullName").value("Update Me"));
        mvc.perform(put("/api/v1/patient-access/patients/" + id).header("If-Match", 1).contentType(MediaType.APPLICATION_JSON)
                .content(PATIENT.replace("Api Patient", "Updated")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2)).andExpect(jsonPath("$.clinicNumber").value(p.get("clinicNumber").asString()));
        mvc.perform(put("/api/v1/patient-access/patients/" + id).header("If-Match", 1).contentType(MediaType.APPLICATION_JSON).content(PATIENT))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(post("/api/v1/patient-access/patients/" + id + "/archive").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\" \"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/patient-access/patients/" + id + "/archive").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"duplicate\"}")).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/patient-access/patients/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void numberingAndClinicNumberEditingAreAdminOnly() throws Exception {
        as("ten_api", "admin", "*");
        mvc.perform(get("/api/v1/patient-access/numbering/default")).andExpect(jsonPath("$.prefix").value("MC"));
        mvc.perform(put("/api/v1/patient-access/numbering/fac_num_api").contentType(MediaType.APPLICATION_JSON).content("{\"prefix\":\"HDB\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.prefix").value("HDB"));
        JsonNode p = body(send("/api/v1/patient-access/patients", PATIENT.replace("fac_api", "fac_num_api"), "k-num"));
        assertThat(p.get("clinicNumber").asString()).startsWith("HDB-");
        String id = p.get("id").asString();
        as("ten_api", "clinician", "*");
        mvc.perform(put("/api/v1/patient-access/numbering/default").contentType(MediaType.APPLICATION_JSON).content("{\"prefix\":\"XX\"}")).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/patient-access/patients/" + id + "/clinic-number").header("If-Match", 1).contentType(MediaType.APPLICATION_JSON)
                .content("{\"clinicNumber\":\"HDB-2026-0900\",\"reason\":\"card\"}")).andExpect(status().isForbidden());
        as("ten_api", "admin", "*");
        mvc.perform(put("/api/v1/patient-access/patients/" + id + "/clinic-number").header("If-Match", 1).contentType(MediaType.APPLICATION_JSON)
                .content("{\"clinicNumber\":\"HDB-2026-0900\",\"reason\":\"card\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.clinicNumber").value("HDB-2026-0900"));
        mvc.perform(put("/api/v1/patient-access/patients/" + id + "/clinic-number").header("If-Match", 2).contentType(MediaType.APPLICATION_JSON)
                .content("{\"clinicNumber\":\"MC-2026-0901\",\"reason\":\"wrong prefix\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void insuranceEnrollAndVerifyFlows() throws Exception {
        as("ten_api", "clinician", "*");
        String pid = body(send("/api/v1/patient-access/patients", PATIENT.replace("Api Patient", "Insured"), "k-ins-p")).get("id").asString();
        String policy = "{\"patientId\":\"" + pid + "\",\"provider\":\"CNPS\",\"policyNumber\":\"POL-API\",\"expiryDate\":\"2027-06-30\",\"coverageLevel\":\"Standard\",\"status\":\"pending_verification\"}";
        send("/api/v1/patient-access/insurance-policies", policy, null).andExpect(status().isBadRequest());
        JsonNode pol = body(send("/api/v1/patient-access/insurance-policies", policy, "k-pol").andExpect(status().isCreated()));
        assertThat(body(send("/api/v1/patient-access/insurance-policies", policy, "k-pol")).get("id").asString()).isEqualTo(pol.get("id").asString());
        send("/api/v1/patient-access/insurance-policies", policy, "k-pol-dup").andExpect(status().isBadRequest());                 // same policy twice
        send("/api/v1/patient-access/insurance-policies", policy.replace("CNPS", "Nope"), "k-pol-bad").andExpect(status().isBadRequest());
        String id = pol.get("id").asString();
        send("/api/v1/patient-access/insurance-policies/" + id + "/verify", "{}", null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("error"));
        mvc.perform(get("/api/v1/patient-access/insurance-policies/" + id)).andExpect(jsonPath("$.status").value("pending_verification"));
        send("/api/v1/patient-access/insurance-policies/" + id + "/verify", "{\"offlineOverrideReason\":\" \"}", null).andExpect(status().isBadRequest());
        send("/api/v1/patient-access/insurance-policies/" + id + "/verify", "{\"offlineOverrideReason\":\"certificate 77\"}", null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("verified")).andExpect(jsonPath("$.isOfflineOverride").value(true))
                .andExpect(jsonPath("$.verifiedBy").value("user-clinician"));
        mvc.perform(get("/api/v1/patient-access/insurance-policies/" + id)).andExpect(jsonPath("$.status").value("active"));
        assertThat(body(mvc.perform(get("/api/v1/patient-access/insurance-policies/" + id + "/verifications"))).get("items").size()).isEqualTo(2);
        JsonNode page1 = body(mvc.perform(get("/api/v1/patient-access/insurance-policies/" + id + "/verifications").param("limit", "1")));
        assertThat(page1.get("items").size()).isEqualTo(1);
        assertThat(page1.get("nextCursor").asString()).isNotBlank();
        JsonNode page2 = body(mvc.perform(get("/api/v1/patient-access/insurance-policies/" + id + "/verifications").param("limit", "1").param("cursor", page1.get("nextCursor").asString())));
        assertThat(page2.get("items").size()).isEqualTo(1);
        assertThat(page2.get("items").get(0).get("id").asString()).isNotEqualTo(page1.get("items").get(0).get("id").asString());
        assertThat(page2.get("nextCursor").isNull()).isTrue();
        assertThat(body(mvc.perform(get("/api/v1/patient-access/insurance-policies").param("patientId", pid))).get("items").size()).isEqualTo(1);
    }

    @Test
    void adminCanMigrateABrowserExportOverHttpAndOthersCannot() throws Exception {
        String req = """
                {"facilityId":"fac_http_mig","dryRun":false,"data":{"patients":[{"id":"hm-1","clinicNumber":"MC-2026-0201","fullName":"Http Migrated","age":50,"gender":"male","phone":"+237600000077","village":"V","knownAllergies":[],"chronicConditions":[],"registeredAt":"2026-01-02T03:04:05.000Z"}],
                 "policies":[],"verificationLogs":[],"inventory":[{"id":"ignored"}],"currentUser":{"id":"u-1"}}}""";
        as("ten_api", "clinician", "*");
        mvc.perform(post("/api/v1/patient-access/migrations").contentType(MediaType.APPLICATION_JSON).content(req)).andExpect(status().isForbidden());
        as("ten_api", "admin", "*");
        JsonNode r = body(mvc.perform(post("/api/v1/patient-access/migrations").contentType(MediaType.APPLICATION_JSON).content(req)).andExpect(status().isOk())
                .andExpect(jsonPath("$.reconciled").value(true)).andExpect(jsonPath("$.entities[0].imported").value(1)));
        assertThat(r.get("entities").get(0).get("checksumMatch").asBoolean()).isTrue();
        mvc.perform(get("/api/v1/patient-access/patients/hm-1")).andExpect(jsonPath("$.clinicNumber").value("MC-2026-0201")).andExpect(jsonPath("$.registeredAt").value("2026-01-02T03:04:05Z"));
        mvc.perform(post("/api/v1/patient-access/migrations").contentType(MediaType.APPLICATION_JSON).content(req.replace("\"dryRun\":false", "\"dryRun\":true")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.dryRun").value(true)).andExpect(jsonPath("$.entities[0].skippedExisting").value(1));
    }
}
