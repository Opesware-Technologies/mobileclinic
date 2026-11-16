package com.opeshealth.specialties;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.public_health.api.PublicHealthAlertsController;
import com.opeshealth.specialties.api.HivProgramRecordsController;
import com.opeshealth.specialties.api.PregnancyRecordsController;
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

/** OpenAPI is the source of truth: every revenue route is declared with the same method, and vice versa; every operation has an API product. */
class ProgramsContractTest {
    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {PregnancyRecordsController.class, com.opeshealth.specialties.api.nephrology.CkdClassificationController.class, HivProgramRecordsController.class, PublicHealthAlertsController.class, com.opeshealth.specialties.api.MigrationController.class, com.opeshealth.public_health.api.MigrationController.class, com.opeshealth.specialties.api.TbDotsRecordsController.class, com.opeshealth.specialties.api.TbDotsMigrationController.class}) {
            String base = c.getAnnotation(RequestMapping.class).value()[0];
            for (Method m : c.getDeclaredMethods()) {
                if (m.getAnnotation(GetMapping.class) != null) routes.add("GET " + join(base, m.getAnnotation(GetMapping.class).value()));
                if (m.getAnnotation(PostMapping.class) != null) routes.add("POST " + join(base, m.getAnnotation(PostMapping.class).value()));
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
            String k = e.getKey();
            if (!k.startsWith("/api/v1/specialties") && !k.startsWith("/api/v1/public-health")) continue;
            if (com.opeshealth.specialties.forms.SpecialtyFormsContractTest.isClinicModulePath(k)) continue;   // Pass 11a clinic modules: own contract test
            if (k.startsWith("/api/v1/specialties/standards/")) continue;   // D5500 standards-based typed depth: SpecialtyPackContractTest
            if (k.startsWith("/api/v1/specialties/maternity/")) continue;   // maternity form records: ClinicalRecords11aBContractTest
            if (k.matches("/api/v1/specialties/(rehabilitation|neurology|cardiology|nephrology|behavioural-health)/.*")) continue;   // Pass 11a clinic forms: ClinicFormsContractTest
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).as(op.getValue().path("operationId").asString()).isNotBlank();
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(16);   // + KDIGO CKD classification calculator (module 29); + TB DOTS list/get/create and importer (10E, D480-D481, intentional contract extension); 9 + specialties and public-health migrations
        for (String create : new String[] {"/api/v1/specialties/pregnancy-records", "/api/v1/specialties/hiv-program-records", "/api/v1/specialties/tb-dots-records", "/api/v1/public-health/public-health-alerts"}) {
            assertThat(spec.at("/paths/" + create.replace("/", "~1") + "/post").toString()).as(create).contains("IdempotencyKeyRequired");
        }
    }
}
