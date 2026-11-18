package com.opeshealth.specialties.forms;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.specialties.api.ent.EntRecordsController;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** OpenAPI and the Pass 11a specialty clinic controllers agree route for route; every operation has a product, the module tag (=> flag api.<key>) and key/If-Match headers. */
public class SpecialtyFormsContractTest {
    static final List<Class<?>> CONTROLLERS = List.of(EntRecordsController.class, com.opeshealth.specialties.api.ophthalmology.OphthalmologyRecordsController.class,
            com.opeshealth.specialties.api.dental.DentalRecordsController.class,
            com.opeshealth.specialties.api.oncology.OncologyRecordsController.class,
            com.opeshealth.specialties.api.oncology.OncologyRegimensController.class,
            com.opeshealth.specialties.api.oncology.OncologyReferenceController.class);
    static final Set<String> KEYS = Set.of("ent", "ophthalmology", "dental", "oncology");

    public static boolean isClinicModulePath(String path) {
        return KEYS.stream().anyMatch(k -> path.startsWith("/api/v1/specialties/" + k + "/"));
    }

    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : CONTROLLERS) {
            String base = c.getAnnotation(RequestMapping.class).value()[0];
            for (Method m : c.getMethods()) {
                if (m.getAnnotation(GetMapping.class) != null) routes.add("GET " + base + m.getAnnotation(GetMapping.class).value()[0]);
                if (m.getAnnotation(PostMapping.class) != null) routes.add("POST " + base + m.getAnnotation(PostMapping.class).value()[0]);
                if (m.getAnnotation(PutMapping.class) != null) routes.add("PUT " + base + m.getAnnotation(PutMapping.class).value()[0]);
            }
        }
        return routes;
    }

    @Test
    void specAndControllersAgree() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> declared = new TreeSet<>();
        for (var e : spec.get("paths").properties()) {
            if (!isClinicModulePath(e.getKey())) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).isEqualTo("specialty-programs");
                String key = e.getKey().split("/")[4];
                assertThat(op.getValue().get("tags").get(0).asString()).isEqualTo(key);
                String params = op.getValue().path("parameters").toString();
                if (op.getKey().equals("post")) assertThat(params).as(e.getKey()).contains("IdempotencyKeyRequired");
                if (op.getKey().equals("put")) assertThat(params).as(e.getKey()).contains("If-Match");
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(5 * KEYS.size() + (KEYS.contains("oncology") ? 4 + 12 : 0));   // oncology: + regimens 4; + module 28 reference data and records 12 (TNM/CTCAE imports and lists, terms, ICD-O, staging 3, adverse events 3)
    }
}
