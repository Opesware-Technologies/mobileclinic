package com.opeshealth.device_interop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.device_interop.api.DeviceInteropProblemAdvice;
import com.opeshealth.device_interop.api.ImagingController;
import com.opeshealth.device_interop.api.LabInterfaceController;
import com.opeshealth.device_interop.api.PartnerBindingsController;
import com.opeshealth.device_interop.api.RemoteMonitoringController;
import com.opeshealth.device_interop.application.ImagingRegistryService;
import com.opeshealth.device_interop.application.LabInterfaceService;
import com.opeshealth.device_interop.application.Ports;
import com.opeshealth.device_interop.application.RemoteMonitoringService;
import com.opeshealth.device_interop.infrastructure.DeviceInteropTestWiring;
import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.diagnostics.domain.LabOrder;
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

/** HTTP-level test of the device-interop API on real PostgreSQL as the NOBYPASSRLS application role: lab interface, imaging references, remote monitoring, flag gate, role-before-body, RLS isolation. */
class DeviceInteropApiTest {
    private static EmbeddedPostgres pg;
    private static MockMvc mvc;
    private static PatientService patients;
    private static LabService labs;
    private static JdbcTemplate app;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String B = "/api/v1/device-interop";
    private static final String UID = "1.2.840.113619.2.55.3.604688119.971.1272";
    /** Synthetic module 86 partners (seeded as the owner): id per name. */
    private static final java.util.Map<String, Long> PARTNERS = new java.util.HashMap<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(DeviceInteropApiTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE di_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_di','DI'),('ten_other','Other'),('ten_off','Off')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_di','api.device_interop',true),('ten_other','api.device_interop',true)");
            for (String[] pr : new String[][] {{"analyser", "DHIS2-REST", "https://lis.example.org"}, {"fhir", "HL7-FHIR-R4", "https://rpm.example.org/fhir"}, {"pacs", "DHIS2-REST", "https://pacs.example.org/dicom-web"},
                                                 {"inactive", "HL7-FHIR-R4", "https://old.example.org"}}) {
                try (var rs = s.executeQuery("INSERT INTO research_ctms.interop_partner_endpoint (tenant_id, name, protocol, base_url, active, created_by) VALUES ('ten_di','" + pr[0] + "','" + pr[1] + "','" + pr[2] + "'," + !"inactive".equals(pr[0]) + ",'seed') RETURNING id")) {
                    rs.next(); PARTNERS.put(pr[0], rs.getLong(1));
                }
            }
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("di_login", "postgres"), "di_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        Clock clock = Clock.systemUTC();
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(clock), clock);
        var idem = new JdbcIdempotencyKeys(app);
        var dir = new PatientAccessPatientDirectory(patients);
        labs = new LabService(tx, new JdbcDiagnosticsRepository(app), dir, new OutboxDiagnosticsEvents(app), idem, clock, 81);
        var w = new DeviceInteropTestWiring(app, tx, patients, labs, idem, clock, 3, new com.opeshealth.research_ctms.infrastructure.JdbcInteropPartnerRepository(app));
        mvc = MockMvcBuilders.standaloneSetup(new LabInterfaceController(w.lab(), flags), new ImagingController(w.imaging(), flags), new RemoteMonitoringController(w.rpm(), flags),
                        new PartnerBindingsController(w.bindings(), flags))
                .setControllerAdvice(new DeviceInteropProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static void as(String tenant, String role, String... fac) { TenantContextHolder.set(new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false)); }

    private static int bindings = 0;

    /** As the tenant admin, binds the caller u-ROLE to a partner for a channel in fac_di (or, for dicomweb, allows the partner's host). */
    private static JsonNode bind(String partner, String channel, String role) throws Exception {
        TenantContext before = TenantContextHolder.get().orElse(null);
        as("ten_di", "admin", "*");
        String actor = role == null ? "null" : "\"u-" + role + "\"";
        String fac = role == null ? "null" : "\"fac_di\"";
        try {
            return body(send(B + "/partner-bindings", "{\"partnerId\":" + PARTNERS.get(partner) + ",\"channel\":\"" + channel + "\",\"actorId\":" + actor + ",\"facilityId\":" + fac + "}", "bind-" + bindings++));
        } finally { if (before != null) TenantContextHolder.set(before); else TenantContextHolder.clear(); }
    }

    private static synchronized void ensureBound(String partner, String channel, String role) throws Exception {
        as("ten_di", "admin", "*");
        JsonNode page = body(mvc.perform(get(B + "/partner-bindings").param("channel", channel)));
        for (JsonNode b : page.get("items")) if (b.get("active").asBoolean() && (role == null ? b.get("actorId").isNull() : ("u-" + role).equals(b.get("actorId").asString()))) return;
        bind(partner, channel, role);
    }

    private static ResultActions send(String url, String body, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    private static String esc(String s) { return JSON.valueToTree(s).toString(); }

    private static Patient newPatient(String tenant, String name) {
        as(tenant, "admin", "*");
        return patients.register(TenantContextHolder.require(), "fac_di", new Patient(null, null, null, null, name, 40, Patient.Gender.MALE, "+237600000051", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static LabOrder newOrder(Patient p) {
        as("ten_di", "clinician", "*");
        return labs.order(TenantContextHolder.require(), new LabService.OrderInput(p.id(), LabOrder.Category.BIOCHEMISTRY, "Glucose", LabOrder.SpecimenType.BLOOD, null, LabOrder.Urgency.ROUTINE, "", null), null);
    }

    private static String hl7(String accession, String patientId, String status, String control) {
        return String.join("\r", "MSH|^~\\&|ANA|LAB|OPES|FAC|20260115093000||ORU^R01|" + control + "|P|2.5.1", "PID|1||" + patientId + "^^^FAC^MR", "OBR|1||" + accession,
                "OBX|1|NM|2345-7^Glucose^LN||95|mg/dL|70-110|N|||" + status, "");
    }

    private static String ingest(String format, String message) { return "{\"format\":\"" + format + "\",\"message\":" + esc(message) + "}"; }

    @Test
    void flagOffIsNotFoundAndRoleIsCheckedBeforeBody() throws Exception {
        as("ten_off", "admin", "*");
        send(B + "/lab-interface/messages", "{}", "k").andExpect(status().isNotFound());
        as("ten_di", "patient", "*");
        send(B + "/lab-interface/messages", "this is not json", "k").andExpect(status().isForbidden());
        send(B + "/imaging/study-references", "garbage", "k").andExpect(status().isForbidden());
        send(B + "/remote-monitoring/observations", "garbage", "k").andExpect(status().isForbidden());
        as("ten_di", "clinician", "*");
        send(B + "/lab-interface/messages", ingest("hl7v2", "x"), "k").andExpect(status().isForbidden());   // clinician reads, never writes the analyser interface
        as("ten_di", "admin", "*");
        send(B + "/lab-interface/messages", "{}", null).andExpect(status().isBadRequest());                 // Idempotency-Key required
        send(B + "/lab-interface/messages", ingest("hl7v2", "not hl7"), "k-bad").andExpect(status().isBadRequest());
    }

    @Test
    void labMessageMatchesOrderByAccessionAndParksTheRest() throws Exception {
        Patient p = newPatient("ten_di", "Lab Patient");
        LabOrder o = newOrder(p);
        // an unbound caller is refused even with an allowed role
        TenantContextHolder.set(new TenantContext("ten_di", Set.of("*"), "u-unbound", Set.of("lab_technician"), false));
        send(B + "/lab-interface/messages", ingest("hl7v2", hl7(o.accessionNumber(), p.clinicNumber(), "F", "C0")), "lab-0").andExpect(status().isForbidden());
        ensureBound("analyser", "lab_results", "lab_technician");
        as("ten_di", "lab_technician", "*");
        JsonNode r = body(send(B + "/lab-interface/messages", ingest("hl7v2", hl7(o.accessionNumber(), p.clinicNumber(), "F", "C1")), "lab-1").andExpect(status().isCreated()));
        assertThat(r.get("message").get("preliminaryCount").asInt()).isEqualTo(1);
        assertThat(r.get("message").get("partnerId").asLong()).isEqualTo(PARTNERS.get("analyser"));
        assertThat(r.get("orders").get(0).get("state").asString()).isEqualTo("preliminary");
        assertThat(r.get("orders").get(0).get("labOrderId").asString()).isEqualTo(o.id());
        String prelimId = r.get("orders").get(0).get("id").asString();
        // preliminary: nothing written to the lab order yet
        as("ten_di", "clinician", "*");
        assertThat(labs.get(TenantContextHolder.require(), o.id()).status()).isNotEqualTo(LabOrder.Status.COMPLETED);
        // retransmission of the same message id is a no-op; the same id with other content is a conflict
        as("ten_di", "lab_technician", "*");
        assertThat(body(send(B + "/lab-interface/messages", ingest("hl7v2", hl7(o.accessionNumber(), p.clinicNumber(), "F", "C1")), "lab-2")).get("replayed").asBoolean()).isTrue();
        send(B + "/lab-interface/messages", ingest("hl7v2", hl7(o.accessionNumber(), p.clinicNumber(), "F", "C1").replace("|95|", "|96|")), "lab-2b").andExpect(status().isConflict());
        // the sending account cannot release; a clinician cannot release; another lab technician / admin can
        mvc.perform(post(B + "/lab-interface/order-results/" + prelimId + "/release").header("If-Match", "1")).andExpect(status().isForbidden());
        as("ten_di", "clinician", "*");
        mvc.perform(post(B + "/lab-interface/order-results/" + prelimId + "/release").header("If-Match", "1")).andExpect(status().isForbidden());
        // feat/rbac-tightening: an admin no longer reads the lab order (clinical content) outside break-glass, so ANOTHER lab technician releases
        TenantContextHolder.set(new TenantContext("ten_di", Set.of("*"), "u-lab-second", Set.of("lab_technician"), false));
        JsonNode rel = body(mvc.perform(post(B + "/lab-interface/order-results/" + prelimId + "/release").header("If-Match", "1")).andExpect(status().isOk()));
        assertThat(rel.get("state").asString()).isEqualTo("released");
        assertThat(rel.get("releasedBy").asString()).isEqualTo("u-lab-second");
        as("ten_di", "clinician", "*");
        assertThat(labs.get(TenantContextHolder.require(), o.id()).status()).isEqualTo(LabOrder.Status.COMPLETED);
        assertThat(labs.get(TenantContextHolder.require(), o.id()).results().get(0).value()).isEqualTo("95");
        as("ten_di", "lab_technician", "*");
        // unknown accession, preliminary result, closed order, other patient: all parked with a reason
        String[][] cases = {{"ACC-1999-001", p.clinicNumber(), "F", "NO_MATCHING_ORDER"}, {o.accessionNumber(), p.clinicNumber(), "F", "ORDER_CLOSED"}};
        int n = 3;
        for (String[] c : cases) {
            JsonNode x = body(send(B + "/lab-interface/messages", ingest("hl7v2", hl7(c[0], c[1], c[2], "C" + n)), "lab-" + n++).andExpect(status().isCreated()));
            assertThat(x.get("orders").get(0).get("state").asString()).isEqualTo("parked");
            assertThat(x.get("orders").get(0).get("parkReason").asString()).isEqualTo(c[3]);
        }
        Patient other = newPatient("ten_di", "Other Patient");
        LabOrder o2 = newOrder(p);
        as("ten_di", "lab_technician", "*");
        assertThat(body(send(B + "/lab-interface/messages", ingest("hl7v2", hl7(o2.accessionNumber(), other.clinicNumber(), "F", "C8")), "lab-8")).get("orders").get(0).get("parkReason").asString()).isEqualTo("PATIENT_MISMATCH");
        JsonNode pre = body(send(B + "/lab-interface/messages", ingest("hl7v2", hl7(o2.accessionNumber(), p.clinicNumber(), "P", "C9")), "lab-9"));
        assertThat(pre.get("orders").get(0).get("parkReason").asString()).isEqualTo("NOT_FINAL");
        // review: assigning a non-final result is refused; reject one, then page the parked list
        String parkedId = pre.get("orders").get(0).get("id").asString();
        mvc.perform(post(B + "/lab-interface/order-results/" + parkedId + "/assign").contentType(MediaType.APPLICATION_JSON).content("{\"accessionNumber\":\"" + o2.accessionNumber() + "\"}")).andExpect(status().isBadRequest());   // If-Match missing
        mvc.perform(post(B + "/lab-interface/order-results/" + parkedId + "/assign").header("If-Match", "1").contentType(MediaType.APPLICATION_JSON).content("{\"accessionNumber\":\"" + o2.accessionNumber() + "\"}")).andExpect(status().isBadRequest());   // still not final
        JsonNode rej = body(mvc.perform(post(B + "/lab-interface/order-results/" + parkedId + "/reject").header("If-Match", "1").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"duplicate run\"}")).andExpect(status().isOk()));
        assertThat(rej.get("state").asString()).isEqualTo("rejected");
        mvc.perform(post(B + "/lab-interface/order-results/" + parkedId + "/reject").header("If-Match", "1").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}")).andExpect(status().isConflict());
        assertThat(body(mvc.perform(get(B + "/lab-interface/order-results").param("state", "parked")).andExpect(status().isOk())).get("items").size()).isGreaterThanOrEqualTo(3);
    }

    @Test
    void astmMessageLandsPreliminary() throws Exception {
        Patient p = newPatient("ten_di", "Astm Patient");
        LabOrder o = newOrder(p);
        String astm = String.join("\r", "H|\\^&|ASTM-1||ANALYSER|||||LIS||P|LIS2-A2|20260115093000", "P|1||" + p.clinicNumber(), "O|1|" + o.accessionNumber() + "||^^^GLU|R",
                "R|1|^^^GLU|5.2|mmol/L|3.9-5.5|N||F||T|20260115092000|20260115092500", "L|1|N", "");
        ensureBound("analyser", "lab_results", "lab_technician");
        as("ten_di", "lab_technician", "*");
        JsonNode r = body(send(B + "/lab-interface/messages", ingest("astm", astm), "astm-1").andExpect(status().isCreated()));
        assertThat(r.get("orders").get(0).get("state").asString()).isEqualTo("preliminary");
        TenantContextHolder.set(new TenantContext("ten_di", Set.of("*"), "u-other-tech", Set.of("lab_technician"), false));
        mvc.perform(post(B + "/lab-interface/order-results/" + r.get("orders").get(0).get("id").asString() + "/release").header("If-Match", "1")).andExpect(status().isOk());
        as("ten_di", "clinician", "*");
        assertThat(labs.get(TenantContextHolder.require(), o.id()).results().get(0).parameter()).isEqualTo("GLU");
    }

    @Test
    void imagingReferenceDicomWebAndFhir() throws Exception {
        Patient p = newPatient("ten_di", "Imaging Patient");
        as("ten_di", "clinician", "*");
        String req0 = "{\"patientId\":\"" + p.id() + "\",\"studyInstanceUid\":\"1.2.3.4\",\"modalities\":[\"CT\"],\"dicomWebBaseUrl\":\"https://pacs.example.org/dicom-web\"}";
        ensureBound("pacs", "dicomweb", null);
        as("ten_di", "clinician", "*");
        send(B + "/imaging/study-references", req0.replace("pacs.example.org", "evil.example.net"), "img-0").andExpect(status().isBadRequest());   // host not allowed for the tenant
        String req = "{\"patientId\":\"" + p.id() + "\",\"studyInstanceUid\":\"" + UID + "\",\"accessionNumber\":\"RAD-1\",\"modalities\":[\"CT\"],\"numberOfSeries\":2,\"numberOfInstances\":120,\"dicomWebBaseUrl\":\"https://pacs.example.org/dicom-web/\"}";
        JsonNode c = body(send(B + "/imaging/study-references", req, "img-1").andExpect(status().isCreated()));
        String id = c.get("id").asString();
        assertThat(c.get("dicomWebBaseUrl").asString()).isEqualTo("https://pacs.example.org/dicom-web");
        assertThat(body(send(B + "/imaging/study-references", req, "img-1")).get("id").asString()).isEqualTo(id);   // idempotent replay
        send(B + "/imaging/study-references", req, "img-2").andExpect(status().isConflict());                    // same UID, other key
        send(B + "/imaging/study-references", req.replace(UID, "1.02.3").replace("img", "x"), "img-3").andExpect(status().isBadRequest());
        send(B + "/imaging/study-references", req.replace("https://", "http://").replace(UID, "1.2.3"), "img-4").andExpect(status().isBadRequest());
        as("ten_di", "radiographer", "*");
        JsonNode links = body(mvc.perform(get(B + "/imaging/study-references/" + id + "/dicomweb")).andExpect(status().isOk()));
        assertThat(links.get("wadoRetrieveStudy").asString()).isEqualTo("https://pacs.example.org/dicom-web/studies/" + UID);
        assertThat(links.get("qidoSearchStudy").asString()).isEqualTo("https://pacs.example.org/dicom-web/studies?StudyInstanceUID=" + UID);
        JsonNode fhir = body(mvc.perform(get(B + "/imaging/study-references/" + id + "/fhir")).andExpect(status().isOk()));
        assertThat(fhir.get("resourceType").asString()).isEqualTo("ImagingStudy");
        assertThat(fhir.get("identifier").get(0).get("value").asString()).isEqualTo("urn:oid:" + UID);
        as("ten_di", "clinician", "*");
        mvc.perform(put(B + "/imaging/study-references/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"available\"}")).andExpect(status().isBadRequest());   // If-Match
        JsonNode u = body(mvc.perform(put(B + "/imaging/study-references/" + id).header("If-Match", "1").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"available\",\"numberOfInstances\":130}")).andExpect(status().isOk()));
        assertThat(u.get("version").asLong()).isEqualTo(2);
        mvc.perform(put(B + "/imaging/study-references/" + id).header("If-Match", "1").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"cancelled\"}")).andExpect(status().isConflict());
        // tenant isolation: another tenant (flag ON) neither sees nor addresses it
        as("ten_other", "clinician", "*");   // feat/rbac-tightening: admin no longer reads study references
        mvc.perform(get(B + "/imaging/study-references/" + id)).andExpect(status().isNotFound());
        assertThat(body(mvc.perform(get(B + "/imaging/study-references"))).get("items")).isEmpty();
    }

    private static String vital(String ident, String loinc, String unit, String value, String patient, String device, String when) {
        return StandardsGoldenVectorsTest.obs(loinc, "x", unit, value).replace("o-" + loinc, ident).replace("Patient/p1", "Patient/" + patient).replace("Device/d1", "Device/" + device).replace("2026-01-15T09:30:00+01:00", when);
    }

    @Test
    void remoteMonitoringDeviceIngestBoundedStorageAndPatientScope() throws Exception {
        Patient p = newPatient("ten_di", "Rpm Patient");
        Patient q = newPatient("ten_di", "Rpm Other");
        as("ten_di", "clinician", "*");
        String dreq = "{\"patientId\":\"" + p.id() + "\",\"deviceIdentifier\":\"SN-001\",\"deviceType\":\"multi_parameter\",\"manufacturer\":\"Acme\"}";
        JsonNode d = body(send(B + "/remote-monitoring/devices", dreq, "dev-1").andExpect(status().isCreated()));
        String dev = d.get("id").asString();
        send(B + "/remote-monitoring/devices", dreq, "dev-2").andExpect(status().isConflict());
        JsonNode dq = body(send(B + "/remote-monitoring/devices", dreq.replace(p.id(), q.id()).replace("SN-001", "SN-002"), "dev-3"));
        // partner authentication: unbound callers are refused; a vitals binding needs an active HL7-FHIR-R4 partner
        send(B + "/remote-monitoring/observations", vital("a0", "8867-4", "/min", "72", p.id(), dev, "2026-01-15T09:29:00Z"), "o-0").andExpect(status().isForbidden());
        as("ten_di", "fhir_partner", "*");
        mvc.perform(get(B + "/remote-monitoring/devices")).andExpect(status().isForbidden());
        as("ten_di", "admin", "*");
        send(B + "/partner-bindings", "{\"partnerId\":" + PARTNERS.get("inactive") + ",\"channel\":\"vitals\",\"actorId\":\"u-x\",\"facilityId\":\"fac_di\"}", "bind-inactive").andExpect(status().isBadRequest());
        send(B + "/partner-bindings", "{\"partnerId\":" + PARTNERS.get("analyser") + ",\"channel\":\"vitals\",\"actorId\":\"u-x\",\"facilityId\":\"fac_di\"}", "bind-proto").andExpect(status().isBadRequest());
        ensureBound("fhir", "vitals", "clinician");
        ensureBound("fhir", "vitals", "fhir_partner");
        as("ten_di", "fhir_partner", "*");
        assertThat(body(mvc.perform(get(B + "/remote-monitoring/devices")).andExpect(status().isOk())).get("items").size()).isGreaterThanOrEqualTo(2);
        as("ten_di", "clinician", "*");
        send(B + "/remote-monitoring/observations", vital("a1", "8867-4", "/min", "72", p.id(), dev, "2026-01-15T09:30:00Z"), "o-1").andExpect(status().isOk());
        // duplicate identifier is idempotent; a device of another patient and an unknown device are refused
        JsonNode dup = body(send(B + "/remote-monitoring/observations", vital("a1", "8867-4", "/min", "72", p.id(), dev, "2026-01-15T09:30:00Z"), "o-2"));
        assertThat(dup.get("duplicates").asInt()).isEqualTo(1);
        send(B + "/remote-monitoring/observations", vital("a2", "8867-4", "/min", "72", p.id(), dq.get("id").asString(), "2026-01-15T09:31:00Z"), "o-3").andExpect(status().isBadRequest());
        send(B + "/remote-monitoring/observations", vital("a3", "8867-4", "/min", "72", p.id(), "nope", "2026-01-15T09:31:00Z"), "o-4").andExpect(status().isNotFound());
        send(B + "/remote-monitoring/observations", vital("a4", "8867-4", "kg", "72", p.id(), dev, "2026-01-15T09:31:00Z"), "o-5").andExpect(status().isBadRequest());
        // Bundle with per-entry outcomes; cap is 3 per patient, the oldest are pruned
        StringBuilder bundle = new StringBuilder("{\"resourceType\":\"Bundle\",\"type\":\"batch\",\"entry\":[");
        for (int i = 0; i < 4; i++) bundle.append(i > 0 ? "," : "").append("{\"resource\":").append(vital("b" + i, "8310-5", "Cel", "36." + i, p.id(), dev, "2026-01-16T0" + i + ":00:00Z")).append("}");
        bundle.append(",{\"resource\":").append(vital("bad", "1234-5", "Cel", "1", p.id(), dev, "2026-01-16T09:00:00Z")).append("}]}");
        JsonNode r = body(send(B + "/remote-monitoring/observations", bundle.toString(), "o-6").andExpect(status().isOk()));
        assertThat(r.get("created").asInt()).isEqualTo(4);
        assertThat(r.get("rejected").asInt()).isEqualTo(1);
        assertThat(r.get("pruned").asInt()).isEqualTo(2);       // 5 stored (1 + 4), cap 3
        JsonNode b = body(mvc.perform(get(B + "/remote-monitoring/patients/" + p.id() + "/observations")).andExpect(status().isOk()));
        assertThat(b.get("resourceType").asString()).isEqualTo("Bundle");
        assertThat(b.get("type").asString()).isEqualTo("searchset");
        assertThat(b.get("entry")).hasSize(3);
        assertThat(b.get("entry").get(0).get("resource").get("effectiveDateTime").asString()).startsWith("2026-01-16T03");   // newest first
        assertThat(body(mvc.perform(get(B + "/remote-monitoring/patients/" + q.id() + "/observations"))).get("entry")).isEmpty();   // patient-scoped
        mvc.perform(get(B + "/remote-monitoring/patients/" + p.id() + "/observations").param("code", "9999-9")).andExpect(status().isBadRequest());
        // tenant isolation, over HTTP and in SQL as the application role
        as("ten_other", "admin", "*");
        mvc.perform(get(B + "/remote-monitoring/patients/" + p.id() + "/observations")).andExpect(status().isNotFound());
        mvc.perform(get(B + "/remote-monitoring/devices/" + dev)).andExpect(status().isNotFound());
        Integer seen = new org.springframework.transaction.support.TransactionTemplate(new DataSourceTransactionManager(app.getDataSource())).execute(s -> {
            app.queryForObject("select set_config('app.tenant_id', 'ten_other', true)", String.class);
            return app.queryForObject("select (select count(*) from patient_engagement.rpm_observation) + (select count(*) from patient_engagement.rpm_device) + (select count(*) from diagnostics.imaging_study_ref) + (select count(*) from diagnostics.lab_interface_message) + (select count(*) from diagnostics.lab_interface_order_result)", Integer.class);
        });
        assertThat(seen).isZero();
    }
}
