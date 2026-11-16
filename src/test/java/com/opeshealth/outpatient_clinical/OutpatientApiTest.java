package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.outpatient_clinical.api.EncountersController;
import com.opeshealth.outpatient_clinical.api.FollowUpsController;
import com.opeshealth.outpatient_clinical.api.OutpatientProblemAdvice;
import com.opeshealth.outpatient_clinical.api.TriageController;
import com.opeshealth.outpatient_clinical.application.EncounterService;
import com.opeshealth.outpatient_clinical.application.FollowUpService;
import com.opeshealth.outpatient_clinical.application.TriageService;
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

/** HTTP-level test of the outpatient_clinical API: JSON binding, headers, flag gate, RFC 9457 errors, on real PostgreSQL as the app role. */
class OutpatientApiTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static MockMvc mvc;
    private static PatientService patients;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String B = "/api/v1/outpatient-clinical";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(OutpatientApiTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE oa_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_oa','OA'),('ten_off','Off'),('ten_ob','OB')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_oa','api.outpatient_clinical',true),('ten_ob','api.outpatient_clinical',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("oa_login", "postgres"), "oa_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(Clock.systemUTC()), Clock.systemUTC());
        var repo = new JdbcOutpatientRepository(app);
        var dir = new PatientAccessPatientDirectory(patients);
        var events = new OutboxOutpatientEvents(app);
        var idem = new JdbcIdempotencyKeys(app);
        mvc = MockMvcBuilders.standaloneSetup(new TriageController(new TriageService(tx, repo, dir, events, idem, Clock.systemUTC()).withGates(com.opeshealth.platform.TestGates.on(com.opeshealth.platform.domain.ClinicalGate.TRIAGE_SCORING, com.opeshealth.platform.domain.ClinicalGate.DECISION_SUPPORT_ALERTS)), flags),
                        new EncountersController(new EncounterService(tx, repo, dir, events, idem, Clock.systemUTC()), flags),
                        new FollowUpsController(new FollowUpService(tx, repo, dir, events, Clock.systemUTC()), flags))
                .setControllerAdvice(new OutpatientProblemAdvice()).build();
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

    private static String patientId(String name) {
        as("ten_oa", "admin", "*");
        Patient p = patients.register(TenantContextHolder.require(), "fac_oa", new Patient(null, null, null, null, name, 40, Patient.Gender.MALE, "+237600000040", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
        return p.id();
    }

    private static String triage(String pid, String extra) {
        return "{\"patientId\":\"" + pid + "\",\"reasonForVisit\":\"Fever\",\"symptoms\":[\"fever\",\"chills\"],\"durationValue\":2,\"durationUnit\":\"days\",\"tookPriorMedication\":false,\"painScore\":8" + extra + "}";
    }

    @Test
    void flagOffTenantsGetProblemDetails404() throws Exception {
        as("ten_off", "clinician", "*");
        send(B + "/preconsults", triage("x", ""), "k").andExpect(status().isNotFound()).andExpect(jsonPath("$.title").value("NOT_FOUND"));
        mvc.perform(get(B + "/preconsults")).andExpect(status().isNotFound());
        mvc.perform(get(B + "/follow-ups")).andExpect(status().isNotFound());
    }

    @Test
    void triageOverHttpComputesAcuityAndAlertsOnTheServer() throws Exception {
        String pid = patientId("Http Triage");
        as("ten_oa", "clinician", "*");
        send(B + "/preconsults", triage(pid, ""), null).andExpect(status().isBadRequest());
        String vit = ",\"vitals\":{\"systolicBp\":85,\"heartRate\":125,\"respiratoryRate\":24,\"temperatureC\":39,\"spO2Percent\":92}";
        JsonNode r = body(send(B + "/preconsults", triage(pid, vit + ",\"triageAcuity\":\"routine\",\"acuity\":\"routine\""), "h-1").andExpect(status().isCreated()));
        assertThat(r.at("/preconsult/triageAcuity").asString()).isEqualTo("emergency");   // client-sent acuity is ignored
        assertThat(r.at("/score/acuity").asString()).isEqualTo("emergency");
        assertThat(r.at("/score/triggers").size()).isGreaterThan(2);
        assertThat(r.at("/alerts").size()).isGreaterThan(0);
        assertThat(r.at("/alerts/0/severity").asString()).isIn("warning", "critical");
        assertThat(r.at("/preconsult/patientName").asString()).isEqualTo("Http Triage");
        assertThat(body(send(B + "/preconsults", triage(pid, vit), "h-1")).at("/preconsult/id").asString()).isEqualTo(r.at("/preconsult/id").asString());   // idempotent retry
        send(B + "/preconsults", triage(pid, vit).replace("Fever", "Different"), "h-1").andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("IDEMPOTENCY_CONFLICT"));
        for (String bad : new String[] {triage(pid, "").replace("\"days\"", "\"years\""), triage(pid, "").replace("\"painScore\":8", "\"painScore\":11"), triage(pid, vit.replace("85", "-5")),
                triage(pid, "").replace("\"reasonForVisit\":\"Fever\"", "\"reasonForVisit\":\" \""), triage(pid, "").replace("\"durationValue\":2,", "")}) {
            send(B + "/preconsults", bad, "bad-" + bad.hashCode()).andExpect(status().isBadRequest());
        }
        send(B + "/preconsults", triage("no-such", ""), "h-2").andExpect(status().isNotFound());
        as("ten_oa", "admin", "*");
        send(B + "/preconsults", triage(pid, ""), "h-3").andExpect(status().isForbidden());
    }

    @Test
    void queueDecisionSupportEncounterAndFollowUpFlow() throws Exception {
        String pid = patientId("Http Flow");
        as("ten_oa", "clinician", "*");
        String visit = body(send(B + "/preconsults", triage(pid, ",\"vitals\":{\"heartRate\":72,\"temperatureC\":36.6}"), "f-1")).at("/preconsult/id").asString();
        JsonNode q = body(mvc.perform(get(B + "/preconsults").param("q", "chills")).andExpect(status().isOk()));
        assertThat(q.at("/items/0/preconsult/id").asString()).isEqualTo(visit);
        assertThat(q.at("/items/0/latestVitals/vitals/heartRate").asDouble()).isEqualTo(72.0);
        send(B + "/decision-support/alerts", "{\"vitals\":{\"spO2Percent\":85,\"bloodGlucoseMgDl\":350},\"age\":30}", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.alerts[0].type").value("hypoxia")).andExpect(jsonPath("$.alerts[1].type").value("hyperglycemia"));
        send(B + "/decision-support/alerts", "{\"vitals\":{\"heartRate\":72},\"age\":30}", null).andExpect(status().isOk()).andExpect(jsonPath("$.alerts").isEmpty());
        send(B + "/decision-support/alerts", "{\"vitals\":{\"heartRate\":72}}", null).andExpect(status().isBadRequest());   // the age is never assumed (D1009)
        String enc = "{\"patientId\":\"" + pid + "\",\"preconsultId\":\"" + visit + "\",\"clinicianName\":\"Dr. Http\",\"clinicianRole\":\"doctor\",\"chiefComplaint\":\"Fever\",\"examinationNotes\":\"ok\",\"primaryDiagnosis\":\"Malaria\","
                + "\"followUpRequired\":true,\"followUpDate\":\"2027-02-01\",\"vitals\":{\"temperatureC\":38.2},"
                + "\"labTests\":[{\"testName\":\"RDT\",\"result\":\"Positive\",\"conductedAt\":\"2026-11-13T09:00:00Z\"}],"
                + "\"prescriptions\":[{\"medicationId\":\"inv-1\",\"medicationName\":\"ACT\",\"dosage\":\"4 tabs\",\"frequency\":\"BD\",\"durationDays\":3,\"quantityDispensed\":24,\"instructions\":\"with food\"}]}";
        send(B + "/encounters", enc, null).andExpect(status().isBadRequest());
        JsonNode rec = body(send(B + "/encounters", enc, "f-enc").andExpect(status().isCreated()).andExpect(jsonPath("$.closedVisits").value(1)));
        assertThat(rec.at("/encounter/prescriptions/0/quantityDispensed").asInt()).isEqualTo(24);
        assertThat(rec.at("/followUp/reason").asString()).isEqualTo("Routine clinical follow-up");
        assertThat(rec.at("/followUp/status").asString()).isEqualTo("pending");
        assertThat(body(mvc.perform(get(B + "/preconsults").param("q", "Http Flow"))).at("/items").size()).isZero();   // this patient's visit left the queue
        assertThat(body(send(B + "/encounters", enc, "f-enc")).at("/encounter/id").asString()).isEqualTo(rec.at("/encounter/id").asString());
        mvc.perform(get(B + "/encounters").param("patientId", pid)).andExpect(jsonPath("$.items[0].primaryDiagnosis").value("Malaria"));
        mvc.perform(get(B + "/encounters/" + rec.at("/encounter/id").asString())).andExpect(status().isOk());
        send(B + "/encounters", enc.replace("\"followUpDate\":\"2027-02-01\",", ""), "f-enc2").andExpect(status().isBadRequest());              // follow-up without a date
        send(B + "/encounters", enc.replace("\"doctor\"", "\"surgeon\""), "f-enc3").andExpect(status().isBadRequest());
        String fu = rec.at("/followUp/id").asString();
        send(B + "/follow-ups/" + fu + "/status", "{\"status\":\"contacted\",\"note\":\"phoned\"}", null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("contacted"))
                .andExpect(jsonPath("$.notes[1].text").value("phoned")).andExpect(jsonPath("$.lastContactedAt").isNotEmpty());
        send(B + "/follow-ups/" + fu + "/status", "{\"status\":\"done\"}", null).andExpect(status().isBadRequest());
        mvc.perform(get(B + "/follow-ups").param("status", "contacted")).andExpect(jsonPath("$.items[0].id").value(fu));
        mvc.perform(get(B + "/follow-ups").param("status", "bogus")).andExpect(status().isBadRequest());
        JsonNode bulk = body(send(B + "/follow-ups/bulk", "{\"patientIds\":[\"" + pid + "\",\"unknown\"],\"dueDate\":\"2027-03-01\",\"reason\":\"Recall\",\"assignedStaff\":\"Nurse\",\"groupName\":\"Spring\"}", null).andExpect(status().isOk()));
        assertThat(bulk.at("/items").size()).isEqualTo(1);
        assertThat(bulk.at("/items/0/reason").asString()).isEqualTo("[Group: Spring] Recall");
        assertThat(bulk.at("/items/0/origin").asString()).isEqualTo("bulk");
        send(B + "/follow-ups/bulk", "{\"patientIds\":[\"" + pid + "\"],\"dueDate\":\"not-a-date\",\"reason\":\"x\",\"assignedStaff\":\"y\"}", null).andExpect(status().isBadRequest());
    }

    @Test
    void vitalsHistoryIsNewestFirstPagedKeepsNullsAndIsTenantAndFacilityScoped() throws Exception {
        String pid = patientId("Http Vitals");
        as("ten_oa", "clinician", "*");
        send(B + "/preconsults", triage(pid, ",\"vitals\":{\"heartRate\":72}"), "v-1").andExpect(status().isCreated());
        send(B + "/preconsults", triage(pid, ",\"vitals\":{\"heartRate\":0}"), "v-2").andExpect(status().isCreated());
        send(B + "/preconsults", triage(pid, ",\"vitals\":{}"), "v-3").andExpect(status().isCreated());   // nothing recorded: no history row
        String enc = "{\"patientId\":\"" + pid + "\",\"clinicianName\":\"Nurse V\",\"clinicianRole\":\"nurse\",\"chiefComplaint\":\"Fever\",\"examinationNotes\":\"ok\",\"primaryDiagnosis\":\"Malaria\","
                + "\"followUpRequired\":false,\"vitals\":{\"temperatureC\":38.2}}";
        send(B + "/encounters", enc, "v-4").andExpect(status().isCreated());

        JsonNode all = body(mvc.perform(get(B + "/patients/" + pid + "/vitals-history")).andExpect(status().isOk()));
        assertThat(all.at("/items").size()).isEqualTo(3);
        assertThat(all.at("/items/0/source").asString()).isEqualTo("encounter");
        assertThat(all.at("/items/0/recordedByRole").asString()).isEqualTo("nurse");
        assertThat(all.at("/items/0/vitals/temperatureC").asDouble()).isEqualTo(38.2);
        assertThat(all.at("/items/0/vitals/heartRate").isNull()).isTrue();               // missing stays null, never defaulted
        assertThat(all.at("/items/1/vitals/heartRate").asDouble()).isEqualTo(0.0);       // a recorded zero is kept
        assertThat(all.at("/items/1/vitals/temperatureC").isNull()).isTrue();
        assertThat(all.at("/items/2/vitals/heartRate").asDouble()).isEqualTo(72.0);
        assertThat(all.at("/items/2/vitals/systolicBp").isNull()).isTrue();

        JsonNode p1 = body(mvc.perform(get(B + "/patients/" + pid + "/vitals-history").param("limit", "2")).andExpect(status().isOk()));
        assertThat(p1.at("/items").size()).isEqualTo(2);
        JsonNode p2 = body(mvc.perform(get(B + "/patients/" + pid + "/vitals-history").param("limit", "2").param("cursor", p1.at("/nextCursor").asString())).andExpect(status().isOk()));
        assertThat(p2.at("/items").size()).isEqualTo(1);
        assertThat(p2.at("/items/0/id").asString()).isEqualTo(all.at("/items/2/id").asString());
        assertThat(p2.at("/nextCursor").isNull()).isTrue();

        as("ten_ob", "clinician", "*");                                                   // another tenant never sees this patient
        mvc.perform(get(B + "/patients/" + pid + "/vitals-history")).andExpect(status().isNotFound());
        as("ten_oa", "clinician", "fac_other");                                           // facility not allowed
        mvc.perform(get(B + "/patients/" + pid + "/vitals-history")).andExpect(status().isForbidden());
        as("ten_oa", "patient", "*");                                                     // role checked first
        mvc.perform(get(B + "/patients/" + pid + "/vitals-history")).andExpect(status().isForbidden());
        as("ten_off", "clinician", "*");                                                  // flag OFF
        mvc.perform(get(B + "/patients/" + pid + "/vitals-history")).andExpect(status().isNotFound());
    }

    @Test
    void facilityAndRoleAreEnforcedOverHttp() throws Exception {
        String pid = patientId("Http Scope");
        as("ten_oa", "clinician", "fac_other");
        send(B + "/preconsults", triage(pid, ""), "s-1").andExpect(status().isForbidden()).andExpect(jsonPath("$.title").value("FACILITY_FORBIDDEN"));
        as("ten_oa", "patient", "*");
        mvc.perform(get(B + "/preconsults")).andExpect(status().isForbidden());
        mvc.perform(get(B + "/encounters").param("patientId", pid)).andExpect(status().isForbidden());
    }
}
