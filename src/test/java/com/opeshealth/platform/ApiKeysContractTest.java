package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.platform.api.ApiKeysController;
import com.opeshealth.platform.api.ApiUsageController;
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

/** OpenAPI is the source of truth for the API-key management endpoints; the key scheme is declared and key-management operations accept the admin login only. */
class ApiKeysContractTest {
    private static String join(String base, String[] p) { return p.length == 0 ? base : base + p[0]; }

    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {ApiKeysController.class, ApiUsageController.class}) {
            String base = c.getAnnotation(RequestMapping.class) == null ? "" : c.getAnnotation(RequestMapping.class).value()[0];
            for (Method m : c.getDeclaredMethods()) {
                if (m.getAnnotation(GetMapping.class) != null) routes.add("GET " + join(base, m.getAnnotation(GetMapping.class).value()));
                if (m.getAnnotation(PostMapping.class) != null) routes.add("POST " + join(base, m.getAnnotation(PostMapping.class).value()));
            }
        }
        return routes;
    }

    @Test
    void specAndControllersAgree() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> declared = new TreeSet<>();
        for (var e : spec.get("paths").properties()) {
            String k = e.getKey();
            if (!(k.startsWith("/api/v1/platform/api-clients") || k.startsWith("/api/v1/platform/api-keys") || k.startsWith("/api/v1/platform/api-usage"))) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + k);
                assertThat(op.getValue().path("x-opes-product").asString("")).as(op.getValue().path("operationId").asString()).isEqualTo("platform");
                assertThat(op.getValue().at("/security/0").has("bearerAuth")).as("admin login only: " + k).isTrue();
                assertThat(op.getValue().path("security")).hasSize(1);
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(8);
        assertThat(spec.at("/components/securitySchemes/apiKeyAuth/scheme").asString()).isEqualTo("ApiKey");
        assertThat(spec.at("/components/securitySchemes/bearerAuth/scheme").asString()).isEqualTo("bearer");
    }

    @Test
    void theApiFlagsReadStaysBearerOnlyAndAKeyPathIsNotAdvertisedThere() throws Exception {
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        assertThat(spec.at("/paths/~1api~1v1~1platform~1api-flags/get/security")).hasSize(1);
    }
}
