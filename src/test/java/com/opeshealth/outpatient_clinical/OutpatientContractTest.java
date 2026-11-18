package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.outpatient_clinical.api.EncountersController;
import com.opeshealth.outpatient_clinical.api.FollowUpsController;
import com.opeshealth.outpatient_clinical.api.RemoteConsultsController;
import com.opeshealth.outpatient_clinical.api.TriageController;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The OpenAPI document is the source of truth: every route the typed outpatient controllers expose is declared with the same method, and vice versa; every operation has an API product. */
class OutpatientContractTest {
    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {TriageController.class, EncountersController.class, FollowUpsController.class, RemoteConsultsController.class, com.opeshealth.outpatient_clinical.api.MigrationController.class, com.opeshealth.outpatient_clinical.api.RemoteConsultMigrationController.class,
                com.opeshealth.outpatient_clinical.api.inbox.ClinicianInboxTasksController.class, com.opeshealth.outpatient_clinical.api.FhirBundleController.class, com.opeshealth.outpatient_clinical.api.ReferralsController.class,
                com.opeshealth.outpatient_clinical.api.flow.SchedulingController.class, com.opeshealth.outpatient_clinical.api.flow.PatientQueueController.class, com.opeshealth.outpatient_clinical.api.ConsultationControlsController.class}) {
            String base = c.getAnnotation(RequestMapping.class).value()[0];
            for (Method m : c.getDeclaredMethods()) {
                if (m.getAnnotation(GetMapping.class) != null) routes.add("GET " + join(base, m.getAnnotation(GetMapping.class).value()));
                if (m.getAnnotation(PostMapping.class) != null) routes.add("POST " + join(base, m.getAnnotation(PostMapping.class).value()));
                if (m.getAnnotation(org.springframework.web.bind.annotation.PutMapping.class) != null) routes.add("PUT " + join(base, m.getAnnotation(org.springframework.web.bind.annotation.PutMapping.class).value()));
            }
        }
        return routes;
    }

    private static String join(String base, String[] p) { return p.length == 0 ? base : base + p[0]; }

    @Test
    void specAndControllersAgree() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> declared = new TreeSet<>();
        for (var e : spec.get("paths").properties()) {
            if (!e.getKey().startsWith("/api/v1/outpatient-clinical")) continue;
            if (e.getKey().startsWith("/api/v1/outpatient-clinical/clinical-scores/")) continue;   // stateless score calculators: ClinicalScoresGoldenTest
            if (e.getKey().startsWith("/api/v1/outpatient-clinical/emergency/")) continue;   // Pass 11a generic records: ClinicalRecords11aBContractTest
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).as(op.getValue().path("operationId").asString()).isNotBlank();
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
<<<<<<< HEAD
        assertThat(declared).hasSize(68);   // + referral extras 9 (events, counter-referral get/post, worklist, external physicians 3, settings 2); + G1 scheduling (14) and patient-queue (11) from the fe/wiring-pack spec (needs PR #246 merged first); typed pack: + referrals (create/list/get/accept/decline/cancel/complete, directory + active toggle);   // + the read-only vitals-history route (D1570-D1573); FHIR bundle export 1 (D592) + clinician inbox 5 (D505) + preconsults 2 + alerts 1 + encounters 3 + follow-ups 4 + remote consults 4 + escalate-to-consult 1 (D80) + migration 1 + remote-consult migration 1 (D211)
=======
        assertThat(declared).hasSize(65);   // + W3 consultation controls 6 (D1069-D1074);   // + G1 scheduling (14) and patient-queue (11) from the fe/wiring-pack spec (needs PR #246 merged first); typed pack: + referrals (create/list/get/accept/decline/cancel/complete, directory + active toggle);   // + the read-only vitals-history route (D1570-D1573); FHIR bundle export 1 (D592) + clinician inbox 5 (D505) + preconsults 2 + alerts 1 + encounters 3 + follow-ups 4 + remote consults 4 + escalate-to-consult 1 (D80) + migration 1 + remote-consult migration 1 (D211)
>>>>>>> origin/main
        for (String create : List.of("/api/v1/outpatient-clinical/preconsults", "/api/v1/outpatient-clinical/encounters", "/api/v1/outpatient-clinical/clinician-inbox-tasks")) {
            assertThat(spec.at("/paths/" + create.replace("/", "~1") + "/post").toString()).as(create).contains("IdempotencyKeyRequired");
        }
    }

    private static final class List { static java.util.List<String> of(String... s) { return java.util.List.of(s); } }
}
