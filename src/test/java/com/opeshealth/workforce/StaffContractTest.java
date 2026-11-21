package com.opeshealth.workforce;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.workforce.api.PayslipsController;
import com.opeshealth.workforce.api.StaffEmployeesController;
import com.opeshealth.workforce.api.StaffShiftsController;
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

/** OpenAPI is the source of truth: every workforce route is declared with the same method, and vice versa; every operation has an API product. */
class StaffContractTest {
    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {StaffEmployeesController.class, com.opeshealth.workforce.api.StaffCredentialsController.class, PayslipsController.class, StaffShiftsController.class, com.opeshealth.workforce.api.PayConfigController.class, com.opeshealth.workforce.api.MigrationController.class, com.opeshealth.workforce.api.ShiftMigrationController.class, com.opeshealth.workforce.api.PayrollSummaryController.class, com.opeshealth.workforce.api.PayrollRunsController.class, com.opeshealth.workforce.api.PayslipAdjustmentsController.class, com.opeshealth.workforce.api.StaffProfilesController.class, com.opeshealth.workforce.api.MyShiftsController.class, com.opeshealth.workforce.api.achievements.MyAchievementsController.class}) {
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
            if (!e.getKey().startsWith("/api/v1/workforce")) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).as(op.getValue().path("operationId").asString()).isNotBlank();
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(101);   // + the 4 my-achievements operations (self only, V60600); + 14 staff ID / staff profile operations (V60580-V60581); + the 27 My shifts operations (V60590); + 8 payroll-run and 3 payslip-adjustment operations (V60420);+ payslip submission and rejection (maker-checker, V60410);+ the 6 staff-credential register operations (D1390); + the 4 pay-change maker-checker operations (D1090); + the legacy-export importers (5C, 6E shifts); + the 12 salary-configuration operations and the payslip pay-source read (D830-D839, intentional contract extension)
        for (String create : new String[] {"/api/v1/workforce/staff-employees", "/api/v1/workforce/payslips", "/api/v1/workforce/staff-shifts"}) {
            assertThat(spec.at("/paths/" + create.replace("/", "~1") + "/post").toString()).as(create).contains("IdempotencyKeyRequired");
        }
    }
}
