package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/** Scenarios 3 and 6: the same operations through /api/v1/sync/push (idempotent replay, conflicts, review queue, no deletes) and a migration dry-run vs real-run. */
class SyncAndMigrationE2eTest extends E2eBase {
    private final RequestPostProcessor admin = login(A, "admin");
    private final RequestPostProcessor clinician = login(A, "clinician");

    private static String change(String op, String entity, String recordId, long base, String action, String payload) {
        return "{\"opId\":\"" + op + "\",\"entity\":\"" + entity + "\",\"recordId\":\"" + recordId + "\",\"facilityId\":\"fac_a\",\"baseVersion\":" + base + ",\"action\":\"" + action + "\",\"payload\":" + payload + "}";
    }

    private JsonNode push(RequestPostProcessor who, String... changes) throws Exception {
        return json(post("/api/v1/sync/push", who, "{\"changes\":[" + String.join(",", changes) + "]}", null).andExpect(status().isOk()));
    }

    private static String st(JsonNode results, int i) { return results.get(i).get("status").asString(); }

    private String patient(String name, String phone, String key) throws Exception {
        return json(post("/api/v1/patient-access/patients", admin,
                "{\"facilityId\":\"fac_a\",\"fullName\":\"" + name + "\",\"age\":30,\"gender\":\"female\",\"phone\":\"" + phone + "\",\"village\":\"V\"}", key).andExpect(status().isCreated())).get("id").asString();
    }

    @Test
    void syncPushAppliesReplaysQueuesReviewsAndNeverDeletes() throws Exception {
        String pid = patient("Synthetic Sync", "+237600000121", "e2e-sy-pt");
        String patientPayload = "{\"facilityId\":\"fac_a\",\"fullName\":\"Synced Offline\",\"age\":41,\"gender\":\"male\",\"phone\":\"+237600000122\",\"village\":\"V\"}";
        // offline-created patient: applied once; same opId = duplicate; same record with a stale base = conflict (patients auto-resolve nothing silently)
        assertThat(st(push(clinician, change("e2e-op-p1", "patient", "dev-pt-1", 0, "UPSERT", patientPayload)), 0)).isEqualTo("APPLIED");
        assertThat(st(push(clinician, change("e2e-op-p1", "patient", "dev-pt-1", 0, "UPSERT", patientPayload)), 0)).isEqualTo("DUPLICATE");
        assertThat(st(push(clinician, change("e2e-op-p2", "patient", "dev-pt-1", 0, "UPSERT", patientPayload)), 0)).isEqualTo("CONFLICT");
        assertThat(owned("select count(*) from patient_access.patient where tenant_id = 'ten_a' and id = 'dev-pt-1'")).isEqualTo(1);

        // one batch, several modules
        String lab = "{\"patientId\":\"" + pid + "\",\"testCategory\":\"hematology\",\"testName\":\"CBC\",\"specimenType\":\"blood\",\"urgency\":\"routine\",\"clinicalIndication\":\"fever\"}";
        String rad = "{\"patientId\":\"" + pid + "\",\"studyType\":\"xray\",\"bodyPart\":\"chest\"}";
        String chat = "{\"channelId\":\"ward-a\",\"text\":\"Bed 3 needs review\",\"senderName\":\"Nurse N\"}";
        String preg = "{\"patientId\":\"" + pid + "\",\"expectedDeliveryDate\":\"2030-01-01\",\"gravidity\":2,\"parity\":1,\"status\":\"active\",\"riskFactors\":[\"anaemia\"]}";
        String stock = "{\"name\":\"Synthetic Tab\",\"genericName\":\"synthetic\",\"category\":\"analgesic\",\"form\":\"tablet\",\"unit\":\"tab\",\"quantity\":100,\"minThreshold\":10,\"batchNumber\":\"B-E2E-S\",\"expiryDate\":\"2031-01-31\"}";
        JsonNode multi = push(clinician, change("e2e-op-l1", "lab_order", "dev-lab-1", 0, "UPSERT", lab), change("e2e-op-r1", "radiology_study", "dev-rad-1", 0, "UPSERT", rad),
                change("e2e-op-c1", "chat_message", "dev-msg-1", 0, "UPSERT", chat), change("e2e-op-g1", "pregnancy_record", "dev-preg-1", 0, "UPSERT", preg),
                change("e2e-op-s1", "stock_receipt", "dev-rcv-1", 0, "UPSERT", stock));
        for (int i = 0; i < 5; i++) assertThat(st(multi, i)).as(multi.get(i).toString()).isEqualTo("APPLIED");
        // a replay of the whole batch under the same opIds applies nothing twice
        JsonNode replay = push(clinician, change("e2e-op-l1", "lab_order", "dev-lab-1", 0, "UPSERT", lab), change("e2e-op-s1", "stock_receipt", "dev-rcv-1", 0, "UPSERT", stock));
        assertThat(st(replay, 0)).isEqualTo("DUPLICATE");
        assertThat(st(replay, 1)).isEqualTo("DUPLICATE");
        assertThat(owned("select count(*) from diagnostics.lab_order where tenant_id = 'ten_a' and patient_id = ?", pid)).isEqualTo(1);
        assertThat(owned("select count(*) from orders_medication.stock_lot where tenant_id = 'ten_a' and batch_number = 'B-E2E-S'")).isEqualTo(1);

        // inpatient: ward and bed through REST, admission and nursing note through sync
        String ward = json(post("/api/v1/inpatient-acute/wards", admin, "{\"facilityId\":\"fac_a\",\"name\":\"Sync Ward\",\"category\":\"general\",\"capacity\":2}", null)).get("id").asString();
        String bed = json(post("/api/v1/inpatient-acute/wards/" + ward + "/beds", admin, "{\"label\":\"SY-01\"}", null)).get("id").asString();
        String adm = "{\"patientId\":\"" + pid + "\",\"bedId\":\"" + bed + "\",\"wardId\":\"" + ward + "\",\"provisionalDiagnosis\":\"Synthetic dx\"}";
        assertThat(st(push(clinician, change("e2e-op-a1", "admission", "dev-adm-1", 0, "UPSERT", adm)), 0)).isEqualTo("APPLIED");
        String admissionId = OWNER.queryForObject("select id from inpatient_acute.admission where tenant_id = 'ten_a' and patient_id = ?", String.class, pid);
        String note = "{\"admissionId\":\"" + admissionId + "\",\"nurseName\":\"Nurse N\",\"vitals\":{\"heartRate\":80},\"observation\":\"Resting\",\"interventions\":\"Fluids\"}";
        assertThat(st(push(clinician, change("e2e-op-n1", "nursing_note", "dev-note-1", 0, "UPSERT", note)), 0)).isEqualTo("APPLIED");
        assertThat(json(get("/api/v1/inpatient-acute/admissions/" + admissionId + "/nursing-notes", clinician)).get("items")).hasSize(1);
        assertThat(json(get("/api/v1/inpatient-acute/beds?wardId=" + ward, clinician)).get("items").get(0).get("status").asString()).isEqualTo("occupied");   // the server owns the bed

        // money entities never auto-merge: a version mismatch goes to the human review queue, and a re-sent payment is never a second payment
        String inv = "{\"patientId\":\"" + pid + "\",\"dueDate\":\"2030-01-31\",\"lines\":[{\"description\":\"Consultation\",\"quantity\":2,\"unitPrice\":5000,\"category\":\"consultation\"}],\"tax\":500,\"discount\":0}";
        assertThat(st(push(admin, change("e2e-op-i1", "invoice", "dev-inv-1", 0, "UPSERT", inv)), 0)).isEqualTo("APPLIED");
        assertThat(st(push(admin, change("e2e-op-i2", "invoice", "dev-inv-1", 0, "UPSERT", inv)), 0)).isEqualTo("REVIEW_QUEUED");
        String invoiceId = OWNER.queryForObject("select id from revenue_cycle.invoice where tenant_id = 'ten_a' and patient_id = ?", String.class, pid);
        String pay = "{\"invoiceId\":\"" + invoiceId + "\",\"amount\":5000,\"method\":\"cash\"}";
        assertThat(st(push(admin, change("e2e-op-y1", "payment", "dev-pay-1", 0, "UPSERT", pay)), 0)).isEqualTo("APPLIED");
        assertThat(st(push(admin, change("e2e-op-y2", "payment", "dev-pay-1", 0, "UPSERT", pay)), 0)).isEqualTo("REVIEW_QUEUED");
        assertThat(owned("select count(*) from revenue_cycle.payment where tenant_id = 'ten_a' and invoice_id = ?", invoiceId)).isEqualTo(1);
        // this flow's two re-sends only: other e2e classes share tenant ten_a and may queue their own review items (D396)
        assertThat(owned("select count(*) from platform.sync_review_queue where tenant_id = 'ten_a' and record_id in ('dev-inv-1', 'dev-pay-1')")).isEqualTo(2);

        // a booking through sync (resource via REST)
        String res = json(post("/api/v1/hospital-operations/resources", admin, "{\"facilityId\":\"fac_a\",\"name\":\"Sync Theatre\",\"category\":\"room\"}", "e2e-sy-res").andExpect(status().isCreated())).get("id").asString();
        String booking = "{\"resourceId\":\"" + res + "\",\"purpose\":\"Surgery\",\"patientId\":\"" + pid + "\",\"startTime\":\"2030-01-01T08:00:00.000Z\",\"endTime\":\"2030-01-01T10:00:00.000Z\"}";
        assertThat(st(push(clinician, change("e2e-op-b1", "resource_booking", "dev-bk-1", 0, "UPSERT", booking)), 0)).isEqualTo("APPLIED");
        assertThat(st(push(clinician, change("e2e-op-b2", "resource_booking", "dev-bk-2", 0, "UPSERT", booking.replace("Surgery", "Clash"))), 0)).isEqualTo("REJECTED");   // overlap: the server decides

        // deletes: no clinical, financial or stock record can be deleted offline (patients are archived, never removed)
        List<String> entities = List.of("encounter", "preconsult", "follow_up", "lab_order", "radiology_study", "admission", "nursing_note", "invoice", "payment", "stock_receipt",
                "resource_booking", "form_submission", "chat_message", "pregnancy_record", "hiv_program_record", "insurance_policy", "insurance_verification");
        for (String e : entities) {
            JsonNode r = push(admin, change("e2e-del-" + e, e, "dev-del-" + e, 0, "DELETE", "{}"));
            assertThat(st(r, 0)).as("DELETE of " + e).isNotEqualTo("APPLIED");
        }
        for (String record : new String[] {"dev-lab-1", "dev-rad-1", "dev-adm-1", "dev-note-1", "dev-inv-1", "dev-pay-1", "dev-rcv-1", "dev-bk-1", "dev-msg-1", "dev-preg-1"}) {
            String entity = switch (record.substring(4, record.indexOf('-', 4))) {
                case "lab" -> "lab_order"; case "rad" -> "radiology_study"; case "adm" -> "admission"; case "note" -> "nursing_note"; case "inv" -> "invoice";
                case "pay" -> "payment"; case "rcv" -> "stock_receipt"; case "bk" -> "resource_booking"; case "msg" -> "chat_message"; default -> "pregnancy_record"; };
            long version = OWNER.queryForObject("select version from platform.sync_records where tenant_id = 'ten_a' and entity = ? and record_id = ?", Long.class, entity, record);
            assertThat(st(push(admin, change("e2e-del2-" + record, entity, record, version, "DELETE", "{}")), 0)).as("DELETE of existing " + entity).isEqualTo("REJECTED");
        }
        assertThat(owned("select count(*) from platform.sync_records where tenant_id = 'ten_a' and deleted")).isZero();
        assertThat(owned("select count(*) from diagnostics.lab_order where tenant_id = 'ten_a' and patient_id = ?", pid)).isEqualTo(1);
        // a patient delete is an archive: the record stays
        assertThat(st(push(admin, change("e2e-del-pt", "patient", "dev-pt-1", 1, "DELETE", "{}")), 0)).isIn("APPLIED", "REJECTED");
        assertThat(owned("select count(*) from patient_access.patient where tenant_id = 'ten_a' and id = 'dev-pt-1'")).isEqualTo(1);

        // pull returns the tenant's own changes, never the other tenant's
        JsonNode pulled = json(get("/api/v1/sync/pull?cursor=0&limit=500", clinician).andExpect(status().isOk()));
        assertThat(pulled.get("records").size()).isGreaterThan(10);
        JsonNode bPull = json(get("/api/v1/sync/pull?cursor=0&limit=500", login(B, "clinician")).andExpect(status().isOk()));
        assertThat(bPull.get("records")).isEmpty();

        // tenant B (every flag OFF) writes nothing through the gated handlers (D121); the handlers that are NOT gated yet are pinned in the ratchet test below
        JsonNode b = push(login(B, "admin"), change("e2e-b-i1", "invoice", "dev-b-3", 0, "UPSERT", inv), change("e2e-b-s1", "stock_receipt", "dev-b-4", 0, "UPSERT", stock));
        for (int i = 0; i < 2; i++) assertThat(st(b, i)).as(b.toString()).isEqualTo("REJECTED");
        assertThat(owned("select count(*) from revenue_cycle.invoice where tenant_id = 'ten_b'")).isZero();
    }

    /**
     * DEFECT E2E-2 (docs/BLOCKERS.md): sync handlers of the other entities do not check the tenant's module flag, so a tenant with the flag OFF can still
     * write through /sync/push although the REST API answers 404 (D121 left them to the coordinator). This is a ratchet: when a handler becomes gated the
     * entity moves into GATED and this test fails until the list is updated, so the gap can only shrink.
     */
    @Test
    void syncModuleFlagGateRatchet() throws Exception {
        List<String> all = List.of("patient", "insurance_policy", "insurance_verification", "preconsult", "encounter", "follow_up", "lab_order", "radiology_study", "admission", "nursing_note",
                "invoice", "payment", "stock_receipt", "resource_booking", "form_submission", "chat_message", "pregnancy_record", "hiv_program_record");
        java.util.TreeSet<String> gated = new java.util.TreeSet<>();
        for (String e : all) {
            for (String role : new String[] {"admin", "clinician"}) {   // the role check may come first, so probe with both staff roles
                JsonNode r = push(login(B, role), change("e2e-gate-" + role + e, e, "dev-gate-" + role + e, 0, "UPSERT", "{}"));
                if (r.get(0).get("detail").asString("").contains("not enabled")) gated.add(e);
            }
        }
        assertThat(gated).as("entities whose sync handler enforces the module flag").containsExactlyInAnyOrder(GATED.toArray(new String[0]));
    }

    /** A client can always send an empty or incomplete payload: that is a per-record REJECTED, never a 500 that aborts (and so poisons) the whole batch. */
    @Test
    void emptyPayloadsAreRejectedPerRecordNeverAServerError() throws Exception {
        List<String> all = List.of("patient", "insurance_policy", "insurance_verification", "preconsult", "encounter", "follow_up", "lab_order", "radiology_study", "admission", "nursing_note",
                "invoice", "payment", "stock_receipt", "resource_booking", "form_submission", "chat_message", "pregnancy_record", "hiv_program_record");
        for (RequestPostProcessor who : List.of(admin, clinician)) {
            for (String e : all) {
                String res = post("/api/v1/sync/push", who, "{\"changes\":[" + change("e2e-empty-" + e + "-" + System.nanoTime(), e, "dev-empty-" + e, 0, "UPSERT", "{}") + "]}", null)
                        .andReturn().getResponse().getContentAsString();
                assertThat(res).as("entity " + e).contains("\"status\":\"REJECTED\"");
            }
        }
    }

    // lab_order, nursing_note, radiology_study, resource_booking gated by D160 (#69); chat_message, form_submission, hiv_program_record, pregnancy_record by D210 (#89)
    private static final List<String> GATED = List.of("admission", "chat_message", "encounter", "follow_up", "form_submission", "insurance_policy", "insurance_verification", "invoice", "lab_order", "nursing_note", "patient", "payment", "preconsult", "pregnancy_record", "radiology_study", "resource_booking", "stock_receipt");   // every sync handler is gated since D251, except hiv_program_record: online-only since D1108, refused before the flag is read

    @Test
    void migrationDryRunAndRealRunReportTheSameCountsAndReRunIsANoOp() throws Exception {
        String data = "{\"resources\":[{\"id\":\"res-1\",\"name\":\"Migrated Theatre\",\"category\":\"room\",\"description\":\"d\",\"status\":\"available\",\"location\":\"L1\"},"
                + "{\"id\":\"res-2\",\"name\":\"Migrated Scanner\",\"category\":\"equipment\",\"description\":\"d\",\"status\":\"maintenance\",\"location\":\"L2\"},"
                + "{\"id\":\"res-3\",\"name\":\"Migrated Theatre\",\"category\":\"room\",\"description\":\"dup name\",\"status\":\"available\",\"location\":\"L3\"}],"
                + "\"bookings\":[{\"id\":\"bk-1\",\"resourceId\":\"res-1\",\"purpose\":\"Surgery\",\"startTime\":\"2030-01-01T08:00:00.000Z\",\"endTime\":\"2030-01-01T10:00:00.000Z\",\"bookedBy\":\"Dr A\",\"status\":\"confirmed\"},"
                + "{\"id\":\"bk-2\",\"resourceId\":\"res-1\",\"purpose\":\"Clash\",\"startTime\":\"2030-01-01T09:00:00.000Z\",\"endTime\":\"2030-01-01T11:00:00.000Z\",\"bookedBy\":\"Dr B\",\"status\":\"confirmed\"}]}";
        String url = "/api/v1/hospital-operations/migrations";
        JsonNode dry = json(post(url, admin, "{\"facilityId\":\"fac_m\",\"dryRun\":true,\"data\":" + data + "}", null).andExpect(status().isOk()));
        assertThat(owned("select count(*) from hospital_operations.resource where tenant_id = 'ten_a' and facility_id = 'fac_m'")).isZero();   // dry run wrote nothing
        JsonNode real = json(post(url, admin, "{\"facilityId\":\"fac_m\",\"dryRun\":false,\"data\":" + data + "}", null).andExpect(status().isOk()));
        assertThat(dry.get("dryRun").asBoolean()).isTrue();
        assertThat(real.get("dryRun").asBoolean()).isFalse();
        assertThat(dry.get("reconciled").asBoolean()).isTrue();
        assertThat(real.get("reconciled").asBoolean()).isTrue();
        assertThat(dry.get("entities").size()).isEqualTo(real.get("entities").size());
        for (int i = 0; i < real.get("entities").size(); i++) {
            JsonNode d = dry.get("entities").get(i), r = real.get("entities").get(i);
            assertThat(d.get("entity").asString()).isEqualTo(r.get("entity").asString());
            assertThat(d.get("source").asInt()).as(d.get("entity").asString()).isEqualTo(r.get("source").asInt());
            assertThat(d.get("imported").asInt()).as(d.get("entity").asString()).isEqualTo(r.get("imported").asInt());
            assertThat(d.get("rejected").asInt()).as(d.get("entity").asString()).isEqualTo(r.get("rejected").asInt());
        }
        assertThat(real.get("entities").get(0).get("imported").asInt()).isEqualTo(2);
        assertThat(real.get("entities").get(0).get("rejected").asInt()).isEqualTo(1);   // duplicate name
        assertThat(real.get("entities").get(1).get("imported").asInt()).isEqualTo(1);   // the clash is rejected
        assertThat(owned("select count(*) from hospital_operations.resource where tenant_id = 'ten_a' and facility_id = 'fac_m'")).isEqualTo(2);
        JsonNode again = json(post(url, admin, "{\"facilityId\":\"fac_m\",\"dryRun\":false,\"data\":" + data + "}", null).andExpect(status().isOk()));
        assertThat(again.get("entities").get(0).get("imported").asInt()).isZero();
        assertThat(again.get("entities").get(0).get("skippedExisting").asInt()).isEqualTo(2);
        assertThat(owned("select count(*) from hospital_operations.resource where tenant_id = 'ten_a' and facility_id = 'fac_m'")).isEqualTo(2);
        // tenant B: 404, and nothing imported for it
        post(url, login(B, "admin"), "{\"facilityId\":\"fac_m\",\"dryRun\":false,\"data\":" + data + "}", null).andExpect(status().isNotFound());
        assertThat(owned("select count(*) from hospital_operations.resource where tenant_id = 'ten_b'")).isZero();
        // a clinician may not run an import
        post(url, clinician, "{\"facilityId\":\"fac_m\",\"dryRun\":true,\"data\":" + data + "}", null).andExpect(status().isForbidden());
    }
}
