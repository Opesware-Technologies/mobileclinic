package com.opeshealth.diagnostics;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.diagnostics.api.LabOrdersController;
import com.opeshealth.diagnostics.api.RadiologyStudiesController;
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

/** The OpenAPI document is the source of truth: every diagnostics route is declared with the same method, and vice versa; every operation has an API product. */
class DiagnosticsContractTest {
    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {LabOrdersController.class, RadiologyStudiesController.class, com.opeshealth.diagnostics.api.MigrationController.class,
                com.opeshealth.diagnostics.api.pathology.PathologyRecordsController.class, com.opeshealth.diagnostics.api.procedures.ProcedureRecordsController.class,
                com.opeshealth.diagnostics.api.DiagnosticsControlsController.class, com.opeshealth.diagnostics.api.LabWorkflowController.class, com.opeshealth.diagnostics.api.RadiologyReportController.class, com.opeshealth.diagnostics.api.DiagnosticsPortalController.class}) {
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
            if (!e.getKey().startsWith("/api/v1/diagnostics")) continue;
            if (e.getKey().startsWith("/api/v1/diagnostics/standards/")) continue;   // D5500 standards-based typed depth: SpecialtyPackContractTest
            if (e.getKey().startsWith("/api/v1/diagnostics/blood-bank/")) continue;   // Pass 11a generic records: ClinicalRecords11aBContractTest
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).as(op.getValue().path("operationId").asString()).isNotBlank();
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(45);   // + patient portal released results (2) + seen receipts (2); lab 6 + radiology 4 + migration 1 + pathology 6 + procedures 6 (D501, D502) + W3: clinic data 10, lab workflow 6, radiology 2, (D1050-D1061)
        for (String create : new String[] {"/api/v1/diagnostics/lab-orders", "/api/v1/diagnostics/radiology-studies", "/api/v1/diagnostics/pathology-records", "/api/v1/diagnostics/procedure-records"}) {
            assertThat(spec.at("/paths/" + create.replace("/", "~1") + "/post").toString()).as(create).contains("IdempotencyKeyRequired");
        }
    }
}
