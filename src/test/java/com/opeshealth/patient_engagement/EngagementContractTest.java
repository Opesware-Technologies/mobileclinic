package com.opeshealth.patient_engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.patient_engagement.api.MessagesController;
import com.opeshealth.patient_engagement.api.NotificationTemplatesController;
import com.opeshealth.patient_engagement.api.NotificationsController;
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

/** OpenAPI is the source of truth: every revenue route is declared with the same method, and vice versa; every operation has an API product. */
class EngagementContractTest {
    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {MessagesController.class, NotificationTemplatesController.class, NotificationsController.class, com.opeshealth.patient_engagement.api.MigrationController.class, com.opeshealth.patient_engagement.api.ChatMigrationController.class, com.opeshealth.patient_engagement.api.ContactOptOutsController.class, com.opeshealth.patient_engagement.api.SecureCommsController.class, com.opeshealth.patient_engagement.api.PortalInboxController.class, com.opeshealth.patient_engagement.api.ClinicalMessagingController.class}) {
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
            if (!e.getKey().startsWith("/api/v1/patient-engagement")) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).as(op.getValue().path("operationId").asString()).isNotBlank();
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(65);   // + 6 Health Chat attachment routes; + disclosure resolution, share purposes get/put; + 17 clinical-messaging routes + 4 portal quote/triage routes; + patient portal inbox + clinic portal messages (6); + delivery receipt (D1480); + the 13 secure-comms routes (module 74); + the 4 contact opt-out routes (G2, module 48) + the legacy-export importers (5C, 6E chat) + notification delivery state (10C, D442)
        for (String create : new String[] {"/api/v1/patient-engagement/notification-templates", "/api/v1/patient-engagement/notifications"}) {
            assertThat(spec.at("/paths/" + create.replace("/", "~1") + "/post").toString()).as(create).contains("IdempotencyKeyRequired");
        }
    }
}
