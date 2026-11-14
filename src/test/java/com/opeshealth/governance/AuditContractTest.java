package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.governance.api.AuditLogEntriesController;
import com.opeshealth.governance.api.PlatformAuditEntriesController;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** OpenAPI is the source of truth for the audit routes; the audit trail is read-only over HTTP (GET only). */
class AuditContractTest {
    @Test
    void specAndControllersAgreeAndThereIsNoWriteRoute() throws Exception {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {AuditLogEntriesController.class, PlatformAuditEntriesController.class}) {
            String base = c.getAnnotation(RequestMapping.class).value()[0];
            for (Method m : c.getDeclaredMethods()) {
                var g = m.getAnnotation(GetMapping.class);
                if (g != null) routes.add("GET " + (g.value().length == 0 ? base : base + g.value()[0]));
                var po = m.getAnnotation(org.springframework.web.bind.annotation.PostMapping.class);
                if (po != null) {
                    assertThat(po.value()).containsExactly("/verifications");                      // the only POST recomputes the chain and writes nothing
                    routes.add("POST " + base + po.value()[0]);
                }
                assertThat(m.getAnnotations()).extracting(a -> a.annotationType().getSimpleName()).doesNotContain("PutMapping", "DeleteMapping", "PatchMapping");
            }
        }
        JsonNode spec = JsonMapper.builder().build().readTree(Files.readString(Path.of("openapi/opes-v1.json")));
        Set<String> declared = new TreeSet<>();
        for (var e : spec.get("paths").properties()) {
            if (!e.getKey().contains("audit-log-entries") && !e.getKey().contains("platform-audit-entries")) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).isNotBlank();
            }
        }
        assertThat(routes).containsExactlyInAnyOrderElementsOf(declared).hasSize(6);
    }
}
