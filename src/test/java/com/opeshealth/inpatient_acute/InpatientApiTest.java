package com.opeshealth.inpatient_acute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.inpatient_acute.api.AdmissionsController;
import com.opeshealth.inpatient_acute.api.BedsController;
import com.opeshealth.inpatient_acute.api.InpatientProblemAdvice;
import com.opeshealth.inpatient_acute.api.WardsController;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.inpatient_acute.infrastructure.JdbcInpatientRepository;
import com.opeshealth.inpatient_acute.infrastructure.OutboxInpatientEvents;
import com.opeshealth.inpatient_acute.infrastructure.PatientAccessPatientDirectory;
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
class InpatientApiTest {
    private static EmbeddedPostgres pg;
    private static MockMvc mvc;
    private static PatientService patients;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String B = "/api/v1/inpatient-acute";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(InpatientApiTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ia_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_ia','IA'),('ten_off','Off')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_ia','api.inpatient_acute',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ia_login", "postgres"), "ia_login", "x");
        var app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        Clock clock = Clock.systemUTC();
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(clock), clock);
        var svc = new InpatientService(tx, new JdbcInpatientRepository(app), new PatientAccessPatientDirectory(patients), new OutboxInpatientEvents(app), new JdbcIdempotencyKeys(app), clock);
        mvc = MockMvcBuilders.standaloneSetup(new WardsController(svc, flags), new BedsController(svc, flags), new AdmissionsController(svc, flags)).setControllerAdvice(new InpatientProblemAdvice()).build();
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

    @Test
    void wardBedAdmissionNoteDischargeOverHttp() throws Exception {
        as("ten_ia", "admin", "*");
        Patient p = patients.register(TenantContextHolder.require(), "fac_ia", new Patient(null, null, null, null, "Http Inpatient", 40, Patient.Gender.MALE, "+237600000070", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
        String ward = body(send(B + "/wards", "{\"facilityId\":\"fac_ia\",\"name\":\"General\",\"category\":\"general\",\"capacity\":2}", null).andExpect(status().isCreated())).get("id").asString();
        String bed = body(send(B + "/wards/" + ward + "/beds", "{\"label\":\"BED-01\"}", null).andExpect(status().isCreated())).get("id").asString();
        as("ten_ia", "clinician", "*");
        send(B + "/admissions", "{\"patientId\":\"" + p.id() + "\",\"bedId\":\"" + bed + "\",\"provisionalDiagnosis\":\"Malaria\"}", null).andExpect(status().isBadRequest());
        JsonNode adm = body(send(B + "/admissions", "{\"patientId\":\"" + p.id() + "\",\"bedId\":\"" + bed + "\",\"provisionalDiagnosis\":\"Malaria\"}", "a1").andExpect(status().isCreated()));
        String id = adm.get("id").asString();
        assertThat(adm.get("status").asString()).isEqualTo("admitted");
        JsonNode note = body(send(B + "/admissions/" + id + "/nursing-notes", "{\"vitals\":{\"heartRate\":90},\"observation\":\"stable\",\"interventions\":\"fluids\"}", null).andExpect(status().isCreated()));
        assertThat(note.get("vitals").get("heartRate").asInt()).isEqualTo(90);
        JsonNode notes = body(mvc.perform(get(B + "/admissions/" + id + "/nursing-notes")).andExpect(status().isOk()));
        assertThat(notes.get("items")).hasSize(1);
        send(B + "/admissions/" + id + "/discharge", "{\"summary\":\"well\"}", null).andExpect(status().isOk());
        JsonNode beds = body(mvc.perform(get(B + "/beds").param("status", "cleaning")).andExpect(status().isOk()));
        assertThat(beds.get("items")).hasSize(1);
        send(B + "/beds/" + bed + "/clean", "", null).andExpect(status().isOk());
        mvc.perform(get(B + "/beds").param("status", "bogus")).andExpect(status().isBadRequest());
    }

    @Test
    void flagOffReturns404() throws Exception {
        as("ten_off", "clinician", "*");
        mvc.perform(get(B + "/admissions")).andExpect(status().isNotFound());
    }
}
