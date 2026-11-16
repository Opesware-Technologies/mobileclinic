package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.research_ctms.api.DeidExportsController;
import com.opeshealth.research_ctms.api.FhirIngestController;
import com.opeshealth.research_ctms.api.PharmacyExportsController;
import com.opeshealth.research_ctms.api.InteropPartnersController;
import com.opeshealth.research_ctms.api.LicensingAgreementsController;
import com.opeshealth.research_ctms.api.PipelinesController;
import com.opeshealth.research_ctms.api.ResearchMigrationController;
import com.opeshealth.research_ctms.api.ScrubbingLogsController;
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

/** OpenAPI is the source of truth: every typed research route is declared with the same method, and vice versa; every operation has an API product. export-jobs stays a generic placeholder (D49). */
class ResearchContractTest {
    private static Set<String> implemented() {
        Set<String> routes = new TreeSet<>();
        for (Class<?> c : new Class<?>[] {LicensingAgreementsController.class, ScrubbingLogsController.class, PipelinesController.class, DeidExportsController.class, ResearchMigrationController.class, InteropPartnersController.class, com.opeshealth.research_ctms.api.PharmacyIngestController.class, FhirIngestController.class, PharmacyExportsController.class}) {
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
            if (!e.getKey().startsWith("/api/v1/research-ctms") || e.getKey().contains("export-jobs")) continue;
            for (var op : e.getValue().properties()) {
                declared.add(op.getKey().toUpperCase() + " " + e.getKey());
                assertThat(op.getValue().path("x-opes-product").asString("")).as(op.getValue().path("operationId").asString()).isNotBlank();
            }
        }
        assertThat(implemented()).containsExactlyInAnyOrderElementsOf(declared);
        assertThat(declared).hasSize(37);      // 5 FHIR ingest / dead-letter routes (BR-021, D1650) + 5 pharmacy export routes (D1651-D1655) + pharmacy ingest, study-salt rotation, scrubbing-log export (module 81); 5 interop-partner routes (module 86) + 15 + the three de-identified export job routes (D135-D139) + the legacy importer (D214-D216); the generic export-jobs placeholder stays excluded
        for (String create : new String[] {"/api/v1/research-ctms/licensing-agreements", "/api/v1/research-ctms/pipelines", "/api/v1/research-ctms/deid-exports"}) {
            assertThat(spec.at("/paths/" + create.replace("/", "~1") + "/post").toString()).as(create).contains("IdempotencyKeyRequired");
        }
        for (String money : new String[] {"cash-payouts", "in-kind-claims"}) {
            assertThat(spec.at("/paths/" + ("/api/v1/research-ctms/licensing-agreements/{facilityId}/" + money).replace("/", "~1") + "/post").toString()).as(money).contains("IdempotencyKeyRequired");
        }
        // the export artefact has no payload, download or recipient in the contract: the job only records the artefact and its checksum
        for (String schema : new String[] {"DeidExportJob", "DeidExportArtefact", "DeidExportRequest"}) {
            for (String forbidden : new String[] {"payload", "data", "downloadUrl", "downloadToken", "recipient"}) assertThat(spec.at("/components/schemas/" + schema + "/properties").has(forbidden)).as(schema + "." + forbidden).isFalse();
        }
        // the pseudonym salt is write-only in the contract
        assertThat(spec.at("/components/schemas/DeidPipeline/properties").has("pseudonymSalt")).isFalse();
        assertThat(spec.at("/components/schemas/DeidPipelineRequest/properties/pseudonymSalt/writeOnly").asBoolean()).isTrue();
    }
}
