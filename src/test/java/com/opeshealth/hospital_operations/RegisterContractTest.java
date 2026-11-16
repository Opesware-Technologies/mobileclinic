package com.opeshealth.hospital_operations;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.hospital_operations.api.FacilityPreparednessController;
import com.opeshealth.hospital_operations.api.MedicalEducationController;
import com.opeshealth.hospital_operations.api.MedicalWasteController;
import com.opeshealth.hospital_operations.api.StaffLearningController;
import com.opeshealth.platform.domain.ApiModules;
import com.opeshealth.platform.domain.ApiProducts;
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

/** OpenAPI is the source of truth for the operational registers (D600): same methods and paths as the controllers, product on every operation, flag = tag, Idempotency-Key on creates, whitelisted flag names. */
class RegisterContractTest {
    private static final Class<?>[] CONTROLLERS = {MedicalWasteController.class, FacilityPreparednessController.class, StaffLearningController.class, MedicalEducationController.class,
            com.opeshealth.hospital_operations.api.PatientTransportController.class, com.opeshealth.hospital_operations.api.AmbulanceFleetController.class, com.opeshealth.hospital_operations.api.MortuaryController.class,
            com.opeshealth.hospital_operations.api.VisitorSecurityController.class,
            // D5400 standards-based typed depth of the same eight modules (/api/v1/operations-pack/...): six operations each, tagged with the module key so the flag is the module's own
            com.opeshealth.operations_pack.api.OperationsPackControllers.MedicalWaste.class, com.opeshealth.operations_pack.api.OperationsPackControllers.FacilityPreparedness.class,
            com.opeshealth.operations_pack.api.OperationsPackControllers.StaffLearning.class, com.opeshealth.operations_pack.api.OperationsPackControllers.MedicalEducation.class,
            com.opeshealth.operations_pack.api.OperationsPackControllers.PatientTransport.class, com.opeshealth.operations_pack.api.OperationsPackControllers.AmbulanceFleet.class,
            com.opeshealth.operations_pack.api.OperationsPackControllers.Mortuary.class, com.opeshealth.operations_pack.api.OperationsPackControllers.VisitorSecurity.class,
            com.opeshealth.hospital_operations.api.RetentionPolicyController.class, com.opeshealth.hospital_operations.api.PartnerEcosystemController.class};
    private static final Set<String> KEYS = Set.of("medical_waste", "facility_preparedness", "staff_learning", "medical_education", "patient_transport", "ambulance_fleet", "mortuary", "visitor_security", "retention_policy", "partner_ecosystem");

    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : CONTROLLERS) {
            String base = c.getAnnotation(RequestMapping.class).value()[0];
            for (Method m : c.getMethods()) {   // inherited handler methods of the shared base
                if (m.getAnnotation(GetMapping.class) != null) routes.add("GET " + base + m.getAnnotation(GetMapping.class).value()[0]);
                if (m.getAnnotation(PostMapping.class) != null) routes.add("POST " + base + m.getAnnotation(PostMapping.class).value()[0]);
                if (m.getAnnotation(PutMapping.class) != null) routes.add("PUT " + base + m.getAnnotation(PutMapping.class).value()[0]);
            }
        }
        return routes;
    }

    @Test
    void specAndControllersAgreeAndEveryOperationHasAProductAndTheTagIsTheFlag() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> declared = new TreeSet<>();
        for (var e : spec.get("paths").properties()) {
            for (var op : e.getValue().properties()) {
                String tag = op.getValue().get("tags").get(0).asString();
                if (!KEYS.contains(tag)) continue;
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                String product = op.getValue().path("x-opes-product").asString("");
                assertThat(product).as(op.getValue().path("operationId").asString()).isNotBlank();
                assertThat(ApiProducts.productFor(e.getKey())).as("gateway product of " + e.getKey()).contains(product);
                assertThat(ApiModules.isModule(tag)).isTrue();
                if (op.getKey().equals("post") && e.getKey().endsWith("/catalogue") || op.getKey().equals("post") && e.getKey().endsWith("/records")) {
                    assertThat(op.getValue().toString()).as(e.getKey()).contains("IdempotencyKeyRequired");
                }
            }
        }
        assertThat(declared).hasSize(8 * (11 + 6) + 2 * 11);   // eleven register operations per module (10) + six operations-pack operations (D5400) for the first eight
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
    }

    @Test
    void theFlagWhitelistInSqlAndJavaAgree() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/platform/V38500__flag_modules_87_89.sql"));
        for (String k : KEYS) {
            assertThat(sql).contains("'" + k + "'");
            assertThat(ApiModules.ALL).contains(k);
        }
    }
}
