package com.opeshealth.hospital_operations;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.hospital_operations.api.BookingsController;
import com.opeshealth.hospital_operations.api.ResourcesController;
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

/** OpenAPI is the source of truth: every hospital-operations route is declared with the same method, and vice versa; every operation has an API product. */
class OperationsContractTest {
    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {ResourcesController.class, BookingsController.class, com.opeshealth.hospital_operations.api.MigrationController.class, com.opeshealth.hospital_operations.api.WorklistController.class, com.opeshealth.hospital_operations.api.EmergencyBroadcastsController.class, com.opeshealth.hospital_operations.api.EmergencyMigrationController.class, com.opeshealth.hospital_operations.api.FacilityAccountController.class, com.opeshealth.hospital_operations.api.EmergencyCodesController.class}) {
            String base = c.getAnnotation(RequestMapping.class).value()[0];
            for (Method m : c.getDeclaredMethods()) {
                if (m.getAnnotation(GetMapping.class) != null) routes.add("GET " + join(base, m.getAnnotation(GetMapping.class).value()));
                if (m.getAnnotation(PostMapping.class) != null) routes.add("POST " + join(base, m.getAnnotation(PostMapping.class).value()));
                if (m.getAnnotation(PutMapping.class) != null) routes.add("PUT " + join(base, m.getAnnotation(PutMapping.class).value()));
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
            if (!e.getKey().startsWith("/api/v1/hospital-operations") || e.getKey().contains("inventory-items")) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).as(op.getValue().path("operationId").asString()).isNotBlank();
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(34);   // + 8 emergency-code catalogue/broadcast operations (alerting standard); + the facility account GET/PUT (D591, parity); + the bed check-in operation (D765, intentional contract extension); + 6 emergency-broadcast operations and its importer (10E, D483-D487, intentional contract extension); + the legacy-export importer (5C) + the 7 care-workflow operations (D370, intentional contract extension)
        for (String create : new String[] {"/api/v1/hospital-operations/resources", "/api/v1/hospital-operations/bookings"}) {
            assertThat(spec.at("/paths/" + create.replace("/", "~1") + "/post").toString()).as(create).contains("IdempotencyKeyRequired");
        }
    }
}
