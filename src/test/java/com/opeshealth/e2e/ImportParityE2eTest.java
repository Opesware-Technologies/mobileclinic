package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Import parity (docs/PARITY_AUDIT.md section 3): the TypeScript engine's own seed export (src/test/resources/parity/ts-seed-export.json, produced by
 * src/db/__tests__/tsSeedExport.test.ts from offlineDb, synthetic demo data) is fed through EVERY admin importer over HTTP. Per entity the test checks
 * source counts against the fixture, the imported/skipped/rejected accounting, the reconciliation checksum, the dry-run == real-run contract, idempotent
 * re-run, key fields read back from the typed tables, and tenant isolation. The expected rejection counts are the recorded, reviewed findings of the audit.
 */
class ImportParityE2eTest extends E2eBase {
    private final RequestPostProcessor admin = login(P, "admin");
    private final RequestPostProcessor saas = loginRoles(P, List.of("admin", "saas_admin"));   // platform audit entries need this role
    private static RequestPostProcessor loginRoles(String tenant, List<String> roles) {
        org.springframework.security.oauth2.jwt.Jwt jwt = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("t").header("alg", "none").subject("u-multi-" + tenant)
                .claim("tenant_id", tenant).claim("realm_access", Map.of("roles", roles)).claim("allowed_facility_ids", List.of("*")).build();
        return org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication(new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(jwt, com.opeshealth.platform.infrastructure.security.KeycloakJwtConverter.authorities(jwt)));
    }

    /** A tenant of its own so the imported seed cannot interfere with the other end-to-end suites that share this database. */
    private static final String P = "ten_p";

    static {
        OWNER.update("INSERT INTO platform.tenants (tenant_id, display_name) VALUES (?, 'Tenant P (import parity)') ON CONFLICT DO NOTHING", P);
        for (String f : MODULE_FLAGS) OWNER.update("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES (?, ?, true) ON CONFLICT DO NOTHING", P, f);
    }

    private static final String FAC = "fac-1";   // the facility id the TypeScript seed carries on its wards and agreements
    private static final JsonNode SEED;

    static {
        try (InputStream in = ImportParityE2eTest.class.getResourceAsStream("/parity/ts-seed-export.json")) { SEED = JSON.readTree(in); } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }

    /** importer: URL, whether it takes a facilityId, and the export key -> TypeScript collection key it reads. */
    private record Importer(String url, boolean facility, Map<String, String> keys) {}

    private static Map<String, String> k(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    private static final List<Importer> IMPORTERS = List.of(
            new Importer("/api/v1/patient-access/migrations", true, k("patients", "patients", "policies", "policies", "verificationLogs", "verificationLogs")),
            new Importer("/api/v1/outpatient-clinical/migrations", true, k("preconsults", "preconsults", "vitals", "vitals", "encounters", "encounters", "followups", "followups")),
            new Importer("/api/v1/outpatient-clinical/migrations/remote-consults", true, k("remoteConsults", "remoteConsults")),
            new Importer("/api/v1/orders-medication/migrations", true, k("inventory", "inventory")),
            new Importer("/api/v1/diagnostics/migrations", true, k("labOrders", "labOrders", "radiologyStudies", "radiologyStudies")),
            new Importer("/api/v1/inpatient-acute/migrations", true, k("wards", "wards", "beds", "beds", "admissions", "admissions", "nursingNotes", "nursingNotes")),
            new Importer("/api/v1/specialties/migrations", true, k("pregnancyRecords", "pregnancyRecords", "hivRecords", "hivRecords")),
            new Importer("/api/v1/public-health/migrations", true, k("alerts", "alerts")),
            new Importer("/api/v1/patient-engagement/migrations/chat-messages", true, k("chatMessages", "messages")),
            new Importer("/api/v1/patient-engagement/migrations", true, k("notificationTemplates", "notificationTemplates", "smsLogs", "smsLogs")),
            new Importer("/api/v1/hospital-operations/migrations", true, k("resources", "resources", "bookings", "bookings")),
            new Importer("/api/v1/workforce/migrations/staff-shifts", true, k("staffShifts", "shifts")),
            new Importer("/api/v1/workforce/migrations", true, k("staffEmployees", "staffEmployees", "payrollSlips", "payrollSlips")),
            new Importer("/api/v1/revenue-cycle/migrations", true, k("invoices", "invoices", "payments", "payments")),
            new Importer("/api/v1/revenue-cycle/tariff-migrations", true, k("tariffPrices", "tariffPrices", "accountingJournal", "accountingJournal")),
            new Importer("/api/v1/revenue-cycle/migrations/cash", true, k("conventions", "payerConventions", "letters", "lettersOfGuarantee", "shifts", "cashierShifts")),
            new Importer("/api/v1/governance/migrations", false, k("terminologyConcepts", "terminologyConcepts", "formTemplates", "versionedForms", "workflowRules", "workflowRules", "changeRequests", "changeRequests")),
            new Importer("/api/v1/governance/migrations/form-submissions", true, k("formSubmissions", "formSubmissions")),
            new Importer("/api/v1/governance/migrations/audit-entries", true, k("auditLogs", "auditLogs", "globalAuditLogs", "globalAuditLogs")),
            new Importer("/api/v1/research-ctms/migrations", true, k("licensingAgreements", "licensingAgreements", "scrubbingLogs", "scrubbingLogs", "deidentificationPipelines", "deidentificationPipelines")));

    private String signedCount;

    /** A pharmacist records the lot-level count of the seed inventory; the pharmacist and the clinic lead (two identities) sign it. */
    private synchronized String stockCountId() {
        try {
            if (signedCount != null) return signedCount;
            ObjectNode root = JSON.createObjectNode().put("facilityId", FAC).put("countedOn", java.time.LocalDate.now().toString());
            var lines = root.putArray("lines");
            for (JsonNode i : SEED.get("inventory")) lines.addObject().put("itemName", i.get("name").asString()).put("genericName", i.get("genericName").asString()).put("category", i.get("category").asString())
                    .put("form", i.get("form").asString()).put("unit", i.get("unit").asString()).put("batchNumber", i.get("batchNumber").asString()).put("expiryDate", i.get("expiryDate").asString()).put("shelf", "S1").put("countedQuantity", i.get("stockQuantity").asInt());
            RequestPostProcessor pharmacist = login(P, "pharmacist");
            String id = json(post("/api/v1/orders-medication/stock-counts", pharmacist, root.toString(), "parity-count").andExpect(status().isCreated())).get("id").asString();
            post("/api/v1/orders-medication/stock-counts/" + id + "/signatures", pharmacist, "{\"signerRole\":\"pharmacist\"}", null).andExpect(status().isOk());
            post("/api/v1/orders-medication/stock-counts/" + id + "/signatures", admin, "{\"signerRole\":\"clinic_lead\"}", null).andExpect(status().isOk());
            return signedCount = id;
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private String body(Importer imp, boolean dryRun) {
        ObjectNode data = JSON.createObjectNode();
        imp.keys().forEach((exportKey, tsKey) -> data.set(exportKey, SEED.get(tsKey)));
        ObjectNode root = JSON.createObjectNode();
        if (imp.facility()) root.put("facilityId", FAC);
        root.put("dryRun", dryRun);
        if (!dryRun && imp.url().equals("/api/v1/orders-medication/migrations")) root.put("countId", stockCountId());   // W2 (Q-C10): opening stock needs a signed count
        root.set("data", data);
        return root.toString();
    }

    /** entity -> [source, imported, skippedExisting, rejected] */
    private Map<String, int[]> run(RequestPostProcessor who, boolean dryRun) throws Exception {
        Map<String, int[]> out = new LinkedHashMap<>();
        for (Importer imp : IMPORTERS) {
            JsonNode rep = json(post(imp.url(), imp.url().endsWith("/audit-entries") ? saas : who, body(imp, dryRun), null).andExpect(status().isOk()));
            assertThat(rep.get("reconciled").asBoolean()).as(imp.url() + " reconciled").isTrue();
            assertThat(rep.get("dryRun").asBoolean()).isEqualTo(dryRun);
            for (JsonNode e : rep.get("entities")) {
                String name = e.get("entity").asString();
                int src = e.get("source").asInt(), imp1 = e.get("imported").asInt(), skip = e.get("skippedExisting").asInt(), rej = e.get("rejected").asInt();
                assertThat(src).as(name + " accounting").isEqualTo(imp1 + skip + rej);
                assertThat(e.get("checksumMatch").asBoolean()).as(name + " checksum").isTrue();
                out.put(name, new int[] {src, imp1, skip, rej});
                if (!dryRun) System.out.println("PARITY-ROW " + name + " " + src + " " + imp1 + " " + skip + " " + rej + " " + e.get("rejections").toString().replaceAll("\\s+", " "));
            }
        }
        return out;
    }

    @org.junit.jupiter.api.AfterAll static void gatesOffForB() { OWNER.update("delete from platform.clinical_gate where tenant_id = ?", B); }

    @Test
    void everyTypeScriptSeedCollectionWithAnImporterIsAccountedForExactly() throws Exception {
        enableClinicalGates(P); enableClinicalGates(B);   // W4: the trial gates are default OFF per tenant; this test exercises the importers and flag gating, not the gates
        // the fixture really contains every collection the importers read (a renamed TypeScript collection fails here, not silently)
        List<String> missing = new ArrayList<>();
        for (Importer imp : IMPORTERS) for (String ts : imp.keys().values()) if (!SEED.has(ts) || !SEED.get(ts).isArray()) missing.add(ts);
        assertThat(missing).isEmpty();

        Map<String, int[]> dry = run(admin, true);
        assertThat(owned("select count(*) from patient_access.patient where tenant_id = 'ten_p' and facility_id = ?", FAC)).isZero();   // a dry run writes nothing
        Map<String, int[]> real = run(admin, false);
        assertThat(real.keySet()).isEqualTo(dry.keySet());
        for (String e : real.keySet()) {
            assertThat(real.get(e)[0]).as(e + " source").isEqualTo(dry.get(e)[0]);
            // a dry run writes nothing, so records that depend on another importer's rows are rejected in it: it can only import fewer, never more
            assertThat(dry.get(e)[1]).as(e + " dry run never imports more than the real run").isLessThanOrEqualTo(real.get(e)[1]);
        }
        EXPECTED.forEach((entity, exp) -> {
            int[] got = real.get(entity);
            assertThat(got).as(entity).isNotNull();
            assertThat(got[0]).as(entity + " source").isEqualTo(exp[0]);
            assertThat(got[1]).as(entity + " imported").isEqualTo(exp[1]);
            assertThat(got[3]).as(entity + " rejected").isEqualTo(exp[2]);
        });
        assertThat(real.keySet()).containsExactlyInAnyOrderElementsOf(EXPECTED.keySet());

        // idempotent re-run: nothing imported twice
        Map<String, int[]> again = run(admin, false);
        for (String e : again.keySet()) {
            assertThat(again.get(e)[1]).as(e + " re-run imports nothing").isZero();
            assertThat(again.get(e)[2]).as(e + " re-run skips what was imported").isEqualTo(real.get(e)[1]);
        }
        keyFieldsAreStoredAsExported();
        agreementsImportOncePerFacility();

        // another tenant sees none of it, and a non-admin may not import
        for (Importer imp : IMPORTERS) post(imp.url(), login(B, "admin"), body(imp, false), null).andExpect(status().isNotFound());
        post(IMPORTERS.get(0).url(), login(P, "clinician"), body(IMPORTERS.get(0), true), null).andExpect(status().isForbidden());
        assertThat(owned("select count(*) from patient_access.patient where tenant_id = 'ten_b'")).isZero();
    }

    /** Licensing agreements belong to tenant-hospital facilities (th-*): one run per facility imports that facility's agreement (the fac-1 run rejects them by design). */
    private void agreementsImportOncePerFacility() throws Exception {
        for (JsonNode a : SEED.get("licensingAgreements")) {
            ObjectNode data = JSON.createObjectNode();
            data.set("licensingAgreements", JSON.createArrayNode().add(a));
            String b = JSON.createObjectNode().put("facilityId", a.get("facilityId").asString()).put("dryRun", false).set("data", data).toString();
            JsonNode rep = json(post("/api/v1/research-ctms/migrations", admin, b, null).andExpect(status().isOk()));
            JsonNode e = rep.get("entities").get(0);
            assertThat(e.get("entity").asString()).isEqualTo("licensingAgreements");
            // never "belongs to another facility" here; a seeded agreement is either imported or, when its legacy hash is the TypeScript placeholder (not the
            // server seal), rejected as "seal mismatch" and never re-sealed (D46)
            assertThat(e.get("source").asInt()).isEqualTo(1);
            assertThat(e.get("imported").asInt() + e.get("rejected").asInt()).as(a.get("id").asString() + " " + e.get("rejections")).isEqualTo(1);
            if (e.get("rejected").asInt() == 1) assertThat(e.get("rejections").get(0).get("reason").asString()).isEqualTo("seal mismatch");
        }
    }

    private static JsonNode first(String ts) { return SEED.get(ts).get(0); }

    private void keyFieldsAreStoredAsExported() {
        JsonNode p = first("patients");
        assertThat(OWNER.queryForObject("select full_name || '|' || clinic_number from patient_access.patient where tenant_id = 'ten_p' and id = ?", String.class, p.get("id").asString()))
                .isEqualTo(p.get("fullName").asString() + "|" + p.get("clinicNumber").asString());
        JsonNode inv = first("invoices");
        assertThat(OWNER.queryForObject("select total_amount from revenue_cycle.invoice where tenant_id = 'ten_p' and id = ?", Long.class, inv.get("id").asString()))
                .isEqualTo(inv.get("totalAmount").asLong());
        JsonNode lot = first("inventory");
        assertThat(OWNER.queryForObject("select name || '|' || batch_number from orders_medication.stock_lot where tenant_id = 'ten_p' and id = ?", String.class, lot.get("id").asString()))
                .isEqualTo(lot.get("name").asString() + "|" + lot.get("batchNumber").asString());
    }

    /** entity -> {source, imported, rejected} for ONE run at facility fac-1: the reviewed outcome of importing the TypeScript seed (reasons in docs/PARITY_AUDIT.md section 3). */
    private static final Map<String, int[]> EXPECTED = new LinkedHashMap<>();

    static {
        for (String row : "patients 7 7 0|policies 4 4 0|verificationLogs 0 0 0|preconsults 3 3 0|vitals 2 2 0|encounters 1 1 0|followups 3 1 2|remoteConsults 5 5 0|inventory 7 7 0|labOrders 0 0 0|radiologyStudies 3 3 0|wards 4 4 0|beds 18 18 0|admissions 5 5 0|nursingNotes 3 3 0|pregnancyRecords 2 1 1|hivRecords 2 2 0|alerts 3 3 0|chatMessages 2 2 0|notificationTemplates 34 34 0|smsLogs 1 1 0|resources 3 3 0|resourceBookings 1 1 0|staffShifts 2 2 0|staffEmployees 7 7 0|payrollSlips 7 0 7|invoices 4 4 0|payments 3 3 0|tariffPrices 7 7 0|accountingJournal 4 4 0|payerConventions 4 4 0|lettersOfGuarantee 3 1 2|cashierShifts 2 1 1|terminologyConcepts 8 8 0|formTemplates 6 6 0|workflowRules 4 4 0|changeRequests 1 1 0|formSubmissions 3 0 3|auditLogs 0 0 0|globalAuditLogs 8 0 8|licensingAgreements 6 0 6|scrubbingLogs 3 3 0|deidentificationPipelines 3 3 0".split("\\|")) {
            String[] f = row.split(" ");
            EXPECTED.put(f[0], new int[] {Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3])});
        }
    }
}
