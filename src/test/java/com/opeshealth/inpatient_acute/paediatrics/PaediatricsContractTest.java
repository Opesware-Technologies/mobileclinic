package com.opeshealth.inpatient_acute.paediatrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.inpatient_acute.api.paediatrics.PaediatricsController;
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

/** OpenAPI is the source of truth for module 24 paediatrics: same routes and methods, tag neonatal (=> flag api.neonatal), imports need an Idempotency-Key. */
class PaediatricsContractTest {
    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        String base = PaediatricsController.class.getAnnotation(RequestMapping.class).value()[0];
        for (Method m : PaediatricsController.class.getDeclaredMethods()) {
            if (m.getAnnotation(GetMapping.class) != null) routes.add("GET " + base + m.getAnnotation(GetMapping.class).value()[0]);
            if (m.getAnnotation(PostMapping.class) != null) routes.add("POST " + base + m.getAnnotation(PostMapping.class).value()[0]);
        }
        return routes;
    }

    @Test
    void specAndControllerAgree() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> declared = new TreeSet<>();
        for (var e : spec.get("paths").properties()) {
            if (!e.getKey().startsWith("/api/v1/inpatient-acute/paediatrics/")) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).as(e.getKey()).isEqualTo("inpatient-ward-management");
                assertThat(op.getValue().get("tags").get(0).asString()).isEqualTo("neonatal");
                if (op.getKey().equals("post") && (e.getKey().endsWith("-references") || e.getKey().endsWith("-schedules"))) assertThat(op.getValue().path("parameters").toString()).contains("IdempotencyKeyRequired");
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(6);   // growth references import+list, growth z-score, immunisation schedules import+list, immunisation assessment
    }
}
