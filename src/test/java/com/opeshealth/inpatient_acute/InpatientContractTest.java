package com.opeshealth.inpatient_acute;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.inpatient_acute.api.AdmissionsController;
import com.opeshealth.inpatient_acute.api.BedsController;
import com.opeshealth.inpatient_acute.api.WardsController;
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

/** OpenAPI is the source of truth: every inpatient route is declared with the same method, and vice versa; every operation has an API product. */
class InpatientContractTest {
    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {WardsController.class, BedsController.class, AdmissionsController.class, com.opeshealth.inpatient_acute.api.IcuFlowsheetsController.class, com.opeshealth.inpatient_acute.api.MigrationController.class, com.opeshealth.inpatient_acute.api.InpatientControlsController.class, com.opeshealth.inpatient_acute.api.News2Controller.class}) {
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
            if (!e.getKey().startsWith("/api/v1/inpatient-acute")) continue;
            if (e.getKey().startsWith("/api/v1/inpatient-acute/neonatal/") || e.getKey().startsWith("/api/v1/inpatient-acute/paediatrics/") || e.getKey().startsWith("/api/v1/inpatient-acute/theatre/")
                    || e.getKey().startsWith("/api/v1/inpatient-acute/nursing/") || e.getKey().startsWith("/api/v1/inpatient-acute/critical-care/")) continue;   // Pass 11a: ClinicalRecords11aBContractTest (+ nursing/critical-care form records)
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).as(op.getValue().path("operationId").asString()).isNotBlank();
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(30);   // + W3 bed controls 12 (D1062-D1068); + migration 1; + 3 icu-flowsheet operations (D420, Pass 10B); + 3 NEWS2 operations (D1010, W1)
        assertThat(spec.at("/paths/" + "/api/v1/inpatient-acute/admissions".replace("/", "~1") + "/post").toString()).contains("IdempotencyKeyRequired");
    }
}
