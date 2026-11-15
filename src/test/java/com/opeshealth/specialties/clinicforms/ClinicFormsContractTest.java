package com.opeshealth.specialties.clinicforms;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.specialties.api.behavioural.BehaviouralHealthFormsController;
import com.opeshealth.specialties.api.cardiology.CardiologyFormsController;
import com.opeshealth.specialties.api.nephrology.NephrologyFormsController;
import com.opeshealth.specialties.api.neurology.NeurologyFormsController;
import com.opeshealth.specialties.api.rehabilitation.RehabilitationFormsController;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** OpenAPI and the five Pass 11a clinic-forms controllers agree route for route (D536); creates need an Idempotency-Key, updates If-Match. */
class ClinicFormsContractTest {
    private static final String PREFIX = "/api/v1/specialties/(rehabilitation|neurology|cardiology|nephrology|behavioural-health)/.*";

    @Test
    void specAndControllersAgree() throws Exception {
        Set<String> implemented = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {RehabilitationFormsController.class, NeurologyFormsController.class, CardiologyFormsController.class, NephrologyFormsController.class, BehaviouralHealthFormsController.class}) {
            String base = c.getAnnotation(RequestMapping.class).value()[0];
            for (Method m : c.getMethods()) {
                if (m.getAnnotation(GetMapping.class) != null) implemented.add("GET " + base + m.getAnnotation(GetMapping.class).value()[0]);
                if (m.getAnnotation(PostMapping.class) != null) implemented.add("POST " + base + m.getAnnotation(PostMapping.class).value()[0]);
                if (m.getAnnotation(PutMapping.class) != null) implemented.add("PUT " + base + m.getAnnotation(PutMapping.class).value()[0]);
            }
        }
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> declared = new TreeSet<>();
        for (var e : spec.get("paths").properties()) {
            if (!e.getKey().matches(PREFIX)) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).isEqualTo("specialty-programs");
                if (op.getKey().equals("post")) assertThat(op.getValue().toString()).contains("IdempotencyKeyRequired");
                if (op.getKey().equals("put")) assertThat(op.getValue().toString()).contains("If-Match");
            }
        }
        assertThat(implemented).hasSize(25).containsExactlyInAnyOrderElementsOf(declared);
    }
}
