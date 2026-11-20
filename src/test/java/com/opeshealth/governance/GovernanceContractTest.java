package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.governance.api.ChangeRequestsController;
import com.opeshealth.governance.api.FormSubmissionsController;
import com.opeshealth.governance.api.FormsController;
import com.opeshealth.governance.api.TerminologyController;
import com.opeshealth.governance.api.WorkflowRulesController;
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

/** OpenAPI is the source of truth: every governance route is declared with the same method, and vice versa; every operation has an API product. */
class GovernanceContractTest {
    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {FormsController.class, FormSubmissionsController.class, TerminologyController.class, com.opeshealth.governance.api.TerminologyImportsController.class, com.opeshealth.governance.api.TerminologyCatalogController.class, WorkflowRulesController.class, ChangeRequestsController.class, com.opeshealth.governance.api.MigrationController.class, com.opeshealth.governance.api.FormSubmissionMigrationController.class,
                com.opeshealth.governance.api.AuditMigrationController.class, com.opeshealth.governance.api.GeneratedDocumentsController.class, com.opeshealth.governance.api.DocumentBrandingController.class, com.opeshealth.governance.api.QualityController.class, com.opeshealth.governance.api.DocumentTemplatesController.class, com.opeshealth.governance.api.ESignaturesController.class, com.opeshealth.governance.api.AccessReviewController.class, com.opeshealth.governance.api.DocumentsPortalController.class, com.opeshealth.governance.api.AuditActivityController.class, com.opeshealth.governance.api.DisclosureReportsController.class}) {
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
            if (!e.getKey().startsWith("/api/v1/governance") || e.getKey().contains("audit-log-entries") || e.getKey().contains("platform-audit-entries")) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).as(op.getValue().path("operationId").asString()).isNotBlank();
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(74);   // + audit trail: activity entity/actor, audit settings get/put, disclosure reports (3); + patient portal documents (1); + document letterhead get/put (audit fix E); typed pack: + e-signatures (5) + access reviews (3); + the 5 versioned document-template operations (list/get/create/update/versions); + the 10 terminology code-system / concept-map catalog routes (module 90) + quality incidents/RCA/CAPA module 76 (14 ops) + generated documents save/list/get/void (D593) + the legacy-export importers (5C, 6E form submissions, 6J audit trail) + terminology-imports (10C, D444)
        for (String create : new String[] {"/api/v1/governance/forms", "/api/v1/governance/forms/{id}/submissions", "/api/v1/governance/terminology-concepts", "/api/v1/governance/workflow-rules", "/api/v1/governance/change-requests"}) {
            assertThat(spec.at("/paths/" + create.replace("/", "~1") + "/post").toString()).as(create).contains("IdempotencyKeyRequired");
        }
    }
}
