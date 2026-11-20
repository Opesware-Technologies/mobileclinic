package com.opeshealth.patient_access;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.patient_access.api.InsurancePoliciesController;
import com.opeshealth.patient_access.api.MigrationController;
import com.opeshealth.patient_access.api.MobilePatientController;
import com.opeshealth.patient_access.api.NumberingController;
import com.opeshealth.patient_access.api.PatientsController;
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

/**
 * Contract test (seed of the "contract tests in CI" requirement): the OpenAPI document is the source of truth, so every route the typed
 * patient_access controllers expose must be declared in openapi/opes-v1.json with the same HTTP method, and every typed operation in the
 * spec must be implemented. Each typed operation must also belong to an API product (x-opes-product).
 */
class PatientAccessContractTest {

    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {PatientsController.class, NumberingController.class, MigrationController.class, InsurancePoliciesController.class, MobilePatientController.class, com.opeshealth.patient_access.api.PatientDetailsController.class}) {
            String base = c.getAnnotation(RequestMapping.class).value()[0];
            for (Method m : c.getDeclaredMethods()) {
                add(routes, "GET", base, m.getAnnotation(GetMapping.class) == null ? null : m.getAnnotation(GetMapping.class).value());
                add(routes, "POST", base, m.getAnnotation(PostMapping.class) == null ? null : m.getAnnotation(PostMapping.class).value());
                add(routes, "PUT", base, m.getAnnotation(PutMapping.class) == null ? null : m.getAnnotation(PutMapping.class).value());
            }
        }
        return routes;
    }

    private static void add(Set<String> routes, String verb, String base, String[] paths) {
        if (paths == null) return;
        routes.add(verb + " " + (paths.length == 0 ? base : base + paths[0]));
    }

    @Test
    void specAndControllersAgreeAndEveryTypedOperationHasAProduct() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> declared = new TreeSet<>();
        for (var e : spec.get("paths").properties()) {
            if (!e.getKey().startsWith("/api/v1/patient-access/patients") && !e.getKey().startsWith("/api/v1/patient-access/insurance-policies")
                    && !e.getKey().startsWith("/api/v1/patient-access/numbering") && !e.getKey().startsWith("/api/v1/patient-access/migrations")
                    && !e.getKey().startsWith("/api/v1/patient-access/wristbands") && !e.getKey().startsWith("/api/v1/patient-access/patient-lookup")
                    && !e.getKey().startsWith("/api/v1/patient-access/registrations")
                    && !e.getKey().equals("/api/v1/patient-access/portal/patients/{id}/emergency-contacts")) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).as(op.getValue().path("operationId").asString() + " must belong to an API product").isNotBlank();
                assertThat(op.getValue().path("operationId").asString("")).isNotBlank();
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(28);   // + portal emergency contacts; + registration with details, date of birth, emergency contacts list/add/remove;   // + mobile practitioner 7 (precautions list/start/end, (banner, wristband issue/lookup, patient-lookup); 6 patient + 2 numbering + 1 migration + 5 insurance operations + age-bracket-stats
    }

    @Test
    void errorsAreProblemDetailsAndMutatingOperationsDeclareIdempotencyOrVersioning() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        assertThat(spec.path("openapi").asString()).startsWith("3.1");
        assertThat(spec.at("/components/responses/Problem/content/application~1problem+json").isMissingNode()).isFalse();
        JsonNode register = spec.at("/paths/~1api~1v1~1patient-access~1patients/post");
        assertThat(register.toString()).contains("IdempotencyKeyRequired");
        JsonNode update = spec.at("/paths/~1api~1v1~1patient-access~1patients~1{id}/put");
        assertThat(update.toString()).contains("If-Match");
        assertThat(spec.at("/paths/~1api~1v1~1patient-access~1insurance-policies/post").toString()).contains("IdempotencyKeyRequired");
    }
}
