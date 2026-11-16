package com.opeshealth;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Pass 11a group B (D512): the OpenAPI document and the generic clinical record controllers (inherited handler methods included) agree, both ways. */
class ClinicalRecords11aBContractTest {
    static final List<Class<?>> CONTROLLERS = List.of(
            com.opeshealth.inpatient_acute.api.neonatal.NeonatalFormRecordsController.class,
            com.opeshealth.diagnostics.api.bloodbank.BloodBankFormRecordsController.class,
            com.opeshealth.diagnostics.api.bloodbank.BloodUnitsController.class,
            com.opeshealth.inpatient_acute.api.theatre.TheatreFormRecordsController.class,
            com.opeshealth.inpatient_acute.api.theatre.TheatreCasesController.class,
            com.opeshealth.outpatient_clinical.api.emergency.EmergencyFormRecordsController.class,
            com.opeshealth.outpatient_clinical.api.emergency.EmergencyVisitsController.class,
            com.opeshealth.inpatient_acute.api.nursing.NursingFormRecordsController.class,
            com.opeshealth.inpatient_acute.api.criticalcare.CriticalCareFormRecordsController.class,
            com.opeshealth.specialties.api.maternity.MaternityFormRecordsController.class);

    static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : CONTROLLERS) {
            String base = c.getAnnotation(RequestMapping.class).value()[0];
            for (Method m : c.getMethods()) {
                RequestMapping rm = AnnotatedElementUtils.findMergedAnnotation(m, RequestMapping.class);
                if (rm == null) continue;
                String p = rm.path().length == 0 ? base : base + rm.path()[0];
                routes.add(rm.method()[0].name() + " " + p);
            }
        }
        return routes;
    }

    @Test
    void specAndControllersAgree() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> bases = new TreeSet<>();
        for (Class<?> c : CONTROLLERS) bases.add(c.getAnnotation(RequestMapping.class).value()[0]);
        Set<String> declared = new TreeSet<>();
        for (var e : spec.get("paths").properties()) {
            if (bases.stream().noneMatch(b -> e.getKey().equals(b) || e.getKey().startsWith(b + "/"))) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).isNotBlank();
                if (op.getKey().equals("post") && e.getKey().equals(e.getKey().replace("{id}", ""))) assertThat(op.getValue().toString()).contains("IdempotencyKeyRequired");
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).isNotEmpty();
    }
}
