package com.opeshealth.specialty_pack;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.specialty_pack.api.SpecialtyPackControllers;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** D5500: OpenAPI and the seven specialty-pack controllers agree route for route; every operation is tagged with the module key (=> existing flag api.&lt;key&gt;) and has the right product, Idempotency-Key and If-Match. */
class SpecialtyPackContractTest {
    private static final Map<Class<?>, String> CONTROLLERS = Map.of(
            SpecialtyPackControllers.AnatomicPathology.class, "anatomic_pathology", SpecialtyPackControllers.ProcedureDiagnostics.class, "procedure_diagnostics", SpecialtyPackControllers.Dental.class, "dental",
            SpecialtyPackControllers.Ophthalmology.class, "ophthalmology", SpecialtyPackControllers.Ent.class, "ent", SpecialtyPackControllers.Cardiology.class, "cardiology", SpecialtyPackControllers.Neurology.class, "neurology");

    private static String join(String base, String[] p) { return p.length == 0 ? base : base + p[0]; }

    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : CONTROLLERS.keySet()) {
            String base = c.getAnnotation(RequestMapping.class).value()[0];
            for (Method m : c.getMethods()) {
                if (m.getAnnotation(GetMapping.class) != null) routes.add("GET " + join(base, m.getAnnotation(GetMapping.class).value()));
                if (m.getAnnotation(PostMapping.class) != null) routes.add("POST " + join(base, m.getAnnotation(PostMapping.class).value()));
                if (m.getAnnotation(PutMapping.class) != null) routes.add("PUT " + join(base, m.getAnnotation(PutMapping.class).value()));
            }
        }
        return routes;
    }

    @Test
    void specAndControllersAgree() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> declared = new TreeSet<>();
        Set<String> bases = new TreeSet<>();
        for (Class<?> c : CONTROLLERS.keySet()) bases.add(c.getAnnotation(RequestMapping.class).value()[0]);
        for (var e : spec.get("paths").properties()) {
            String k = e.getKey();
            if (bases.stream().noneMatch(b -> k.startsWith(b + "/"))) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + k);
                String module = CONTROLLERS.entrySet().stream().filter(c -> k.startsWith(c.getKey().getAnnotation(RequestMapping.class).value()[0] + "/")).findFirst().orElseThrow().getValue();
                assertThat(op.getValue().get("tags").get(0).asString()).as(k).isEqualTo(module);
                assertThat(op.getValue().path("x-opes-product").asString("")).as(k).isEqualTo(k.startsWith("/api/v1/diagnostics/") ? "lab-imaging-results" : "specialty-programs");
                String params = op.getValue().path("parameters").toString();
                if (op.getKey().equals("post") && !k.endsWith("/review")) assertThat(params).as(k).contains("IdempotencyKeyRequired");
                if (op.getKey().equals("put") || k.endsWith("/review")) assertThat(params).as(k).contains("If-Match");
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(7 * 6 + 1);   // six operations per module (standards, rule-config, record, list, get, review) + the CAP checklist import
    }
}
