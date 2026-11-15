package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.orders_medication.application.DispenseConsumer;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/**
 * Scenario 1: register -> stock -> triage -> encounter (prescription + lab test) -> lab order result -> invoice -> payment -> follow-up, over HTTP with
 * real security, then the cross-module effects (outbox rows, stock deduction through the dispense consumer, audit) and tenant B seeing nothing.
 */
class ClinicalFlowE2eTest extends RxE2eBase {
    @Autowired DispenseConsumer dispense;

    private final RequestPostProcessor admin = login(A, "admin");
    private final RequestPostProcessor clinician = login(A, "clinician");

    @Test
    void registerToFollowUpAcrossModules() throws Exception {
        // 1. patient (patient_access)
        JsonNode patient = json(post("/api/v1/patient-access/patients", admin,
                "{\"facilityId\":\"fac_a\",\"fullName\":\"Synthetic Flow\",\"age\":34,\"gender\":\"female\",\"phone\":\"+237600000101\",\"village\":\"Village A\",\"preferredLanguage\":\"fr\"}", "e2e-pt-1")
                .andExpect(status().isCreated()));
        String pid = patient.get("id").asString();
        assertThat(patient.get("clinicNumber").asString()).isNotBlank();
        // idempotent replay returns the same patient and creates nothing new
        assertThat(json(post("/api/v1/patient-access/patients", admin,
                "{\"facilityId\":\"fac_a\",\"fullName\":\"Synthetic Flow\",\"age\":34,\"gender\":\"female\",\"phone\":\"+237600000101\",\"village\":\"Village A\",\"preferredLanguage\":\"fr\"}", "e2e-pt-1")).get("id").asString()).isEqualTo(pid);
        assertThat(owned("select count(*) from patient_access.patient where tenant_id = 'ten_a' and id = ?", pid)).isEqualTo(1);

        // 2. stock lot to dispense from (orders_medication)
        JsonNode lot = json(post("/api/v1/orders-medication/stock-lots", clinician,
                "{\"facilityId\":\"fac_a\",\"name\":\"Synthetic ACT\",\"genericName\":\"g\",\"category\":\"antimalarial\",\"form\":\"tablet\",\"unit\":\"strips\",\"quantity\":40,\"minThreshold\":10,\"batchNumber\":\"B-E2E\",\"expiryDate\":\"2031-01-01\"}", "e2e-lot-1")
                .andExpect(status().isCreated()));
        String lotId = lot.get("id").asString();

        // 3. triage (outpatient_clinical)
        JsonNode visit = json(post("/api/v1/outpatient-clinical/preconsults", clinician,
                "{\"patientId\":\"" + pid + "\",\"reasonForVisit\":\"Fever\",\"symptoms\":[\"fever\"],\"durationValue\":2,\"durationUnit\":\"days\",\"tookPriorMedication\":false,\"painScore\":3,"
                        + "\"vitals\":{\"heartRate\":72,\"temperatureC\":38.5}}", "e2e-tri-1").andExpect(status().isCreated()));
        String visitId = visit.at("/preconsult/id").asString();

        // 4. encounter with a prescription and an embedded lab test; closes the visit and creates a follow-up
        String enc = "{\"patientId\":\"" + pid + "\",\"preconsultId\":\"" + visitId + "\",\"clinicianName\":\"Dr. Synthetic\",\"clinicianRole\":\"doctor\",\"chiefComplaint\":\"Fever\","
                + "\"examinationNotes\":\"ok\",\"primaryDiagnosis\":\"Malaria\",\"followUpRequired\":true,\"followUpDate\":\"2027-02-01\",\"vitals\":{\"temperatureC\":38.2},"
                + "\"labTests\":[{\"testName\":\"RDT\",\"result\":\"Positive\",\"conductedAt\":\"2026-11-13T09:00:00Z\"}],"
                + "\"prescriptions\":[{\"medicationId\":\"" + lotId + "\",\"medicationName\":\"Synthetic ACT\",\"dosage\":\"4 tabs\",\"frequency\":\"BD\",\"durationDays\":3,\"quantityDispensed\":24,\"instructions\":\"with food\"}]}";
        JsonNode rec = json(post("/api/v1/outpatient-clinical/encounters", clinician, enc, "e2e-enc-1").andExpect(status().isCreated()));
        assertThat(rec.get("closedVisits").asInt()).isEqualTo(1);
        String followUpId = rec.at("/followUp/id").asString();
        assertThat(json(post("/api/v1/outpatient-clinical/encounters", clinician, enc, "e2e-enc-1")).at("/encounter/id").asString()).isEqualTo(rec.at("/encounter/id").asString());
        assertThat(owned("select count(*) from outpatient_clinical.encounter where tenant_id = 'ten_a' and patient_id = ?", pid)).isEqualTo(1);

        // 5. lab order -> specimen -> result (diagnostics)
        JsonNode order = json(post("/api/v1/diagnostics/lab-orders", clinician,
                "{\"patientId\":\"" + pid + "\",\"testCategory\":\"hematology\",\"testName\":\"FBC\",\"specimenType\":\"blood\",\"urgency\":\"urgent\"}", "e2e-lab-1").andExpect(status().isCreated()));
        String orderId = order.get("id").asString();
        post("/api/v1/diagnostics/lab-orders/" + orderId + "/specimen", clinician, "{\"specimenStatus\":\"collected\",\"note\":\"ok\"}", null).andExpect(status().isOk());
        JsonNode done = json(post("/api/v1/diagnostics/lab-orders/" + orderId + "/results", clinician,
                "{\"results\":[{\"parameter\":\"Hb\",\"value\":\"5\",\"unit\":\"g/dL\",\"referenceRange\":\"12-16\",\"flag\":\"critical\"}],\"interpretation\":\"severe\"}", null).andExpect(status().isOk()));
        assertThat(done.get("status").asString()).isEqualTo("completed");
        assertThat(done.get("hasCriticalResult").asBoolean()).isTrue();

        // 6. invoice -> payment (revenue_cycle); money is whole XAF
        JsonNode inv = json(post("/api/v1/revenue-cycle/invoices", admin,
                "{\"patientId\":\"" + pid + "\",\"dueDate\":\"2030-01-31\",\"lines\":[{\"description\":\"Consult\",\"quantity\":2,\"unitPrice\":5000,\"category\":\"consultation\"}],\"tax\":0,\"discount\":1000}", "e2e-inv-1")
                .andExpect(status().isCreated()));
        assertThat(inv.get("totalAmount").asLong()).isEqualTo(9000);
        String invId = inv.get("id").asString();
        post("/api/v1/revenue-cycle/invoices/" + invId + "/payments", admin, "{\"amount\":9000,\"method\":\"cash\"}", "e2e-pay-1").andExpect(status().isCreated());
        assertThat(json(get("/api/v1/revenue-cycle/invoices/" + invId, admin)).get("status").asString()).isEqualTo("paid");
        post("/api/v1/revenue-cycle/invoices/" + invId + "/payments", admin, "{\"amount\":1,\"method\":\"cash\"}", "e2e-pay-2").andExpect(status().isBadRequest());   // nothing left to pay

        // 7. follow-up (outpatient_clinical)
        assertThat(json(post("/api/v1/outpatient-clinical/follow-ups/" + followUpId + "/status", clinician, "{\"status\":\"contacted\",\"note\":\"phoned\"}", null)
                .andExpect(status().isOk())).get("status").asString()).isEqualTo("contacted");

        // ---- cross-module effects -------------------------------------------------------------------------------------------------
        List<String> events = OWNER.queryForList("select event_type from platform.outbox_events where tenant_id = 'ten_a'", String.class);
        assertThat(events).contains("outpatient_clinical.encounter.recorded", "outpatient_clinical.follow_up.created");
        assertThat(events).anyMatch(e -> e.startsWith("patient_access.")).anyMatch(e -> e.startsWith("diagnostics.")).anyMatch(e -> e.startsWith("revenue_cycle."));
        // the idempotent replay published nothing: counted for THIS flow's encounter only, because other e2e classes share the tenant and database (D394)
        assertThat(OWNER.queryForList("select event_type from platform.outbox_events where tenant_id = 'ten_a' and event_type = 'outpatient_clinical.encounter.recorded' and aggregate_id = ?",
                String.class, rec.at("/encounter/id").asString())).hasSize(1);

        // W1 (D1017): saving the consultation NEVER deducts stock. The consumer only consumes the encounter event.
        TenantContext system = new TenantContext(A, Set.of("*"), "system:dispense", Set.of(DispenseConsumer.SYSTEM_ROLE), false);
        DispenseConsumer.Result r = dispense.drain(system, 100);
        assertThat(r.events()).isGreaterThanOrEqualTo(1);
        assertThat(r.movements()).isZero();
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lotId, clinician).andExpect(status().isOk())).get("stockQuantity").asInt()).isEqualTo(40);
        // order (licensed prescriber) -> verify (pharmacist) -> dispense in two steps (partial dispensing): stock moves only now, by the quantity actually supplied
        RequestPostProcessor pharmacist = login(A, "pharmacist");
        String encId = rec.at("/encounter/id").asString();
        JsonNode ord = json(post("/api/v1/orders-medication/prescription-orders", clinician, "{\"encounterId\":\"" + encId + "\",\"prescriberLicenceNumber\":\"LIC-FLOW\",\"signatureRef\":\"SIG-FLOW\","
                + "\"lines\":[{\"medicationId\":\"" + lotId + "\",\"medicationName\":\"Synthetic ACT\",\"dosage\":\"4 tabs\",\"frequency\":\"BD\",\"durationDays\":3,\"quantity\":24,\"instructions\":\"with food\"}]}", "e2e-flow-rx").andExpect(status().isCreated()));
        assertThat(ord.get("state").asString()).isEqualTo("ordered");
        String rxOrderId = ord.get("id").asString();
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lotId, clinician)).get("stockQuantity").asInt()).isEqualTo(40);
        JsonNode ver = json(sendIfMatch("POST", "/api/v1/orders-medication/prescription-orders/" + rxOrderId + "/verification", pharmacist, null, null, ord.get("version").asLong()).andExpect(status().isOk()));
        JsonNode p1 = json(sendIfMatch("POST", "/api/v1/orders-medication/prescription-orders/" + rxOrderId + "/dispensings", pharmacist, "{\"items\":[{\"lineNo\":0,\"quantity\":10}]}", "e2e-flow-d1", ver.get("version").asLong()).andExpect(status().isOk()));
        assertThat(p1.at("/order/state").asString()).isEqualTo("partially_dispensed");
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lotId, clinician)).get("stockQuantity").asInt()).isEqualTo(30);
        JsonNode p2 = json(sendIfMatch("POST", "/api/v1/orders-medication/prescription-orders/" + rxOrderId + "/dispensings", pharmacist, "{\"items\":[{\"lineNo\":0,\"quantity\":14}]}", "e2e-flow-d2", p1.at("/order/version").asLong()).andExpect(status().isOk()));
        assertThat(p2.at("/order/state").asString()).isEqualTo("dispensed");
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lotId, clinician)).get("stockQuantity").asInt()).isEqualTo(16);
        assertThat(dispense.drain(system, 100).movements()).isZero();   // replay is a no-op
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lotId + "/movements", clinician)).get("items")).hasSize(3);   // receipt + two dispenses

        // audit: the tenant trail verifies (the chain is intact) and is readable only for admins
        get("/api/v1/governance/audit-log-entries", clinician).andExpect(status().isForbidden());
        JsonNode verified = json(post("/api/v1/governance/audit-log-entries/verifications", admin, null, null).andExpect(status().isOk()));
        assertThat(verified.get("intact").asBoolean()).isTrue();
        // D250 (closes E2E-3): the clinical and financial write paths fill the tenant chain with the TypeScript AuditAction vocabulary, once per business step
        // (idempotent replays add nothing), with the verified actor, PHI-free details, and nothing in tenant B; the chain above verified intact with them in it
        String q = "select count(*) from governance.audit_entry where tenant_id = 'ten_a' and chain = 'tenant' and action = ? and entity_id = ?";
        assertThat(owned(q, "CREATE_PATIENT", pid)).isEqualTo(1);
        assertThat(owned(q, "RESTOCK_INVENTORY", lotId)).isEqualTo(1);
        assertThat(owned(q, "CREATE_TRIAGE", visitId)).isEqualTo(1);
        assertThat(owned(q, "CREATE_ENCOUNTER", rec.at("/encounter/id").asString())).isEqualTo(1);
        assertThat(owned(q, "CREATE_LAB_ORDER", orderId)).isEqualTo(1);
        assertThat(owned(q, "UPDATE_LAB_ORDER", orderId)).isEqualTo(2);   // specimen collected + results recorded
        assertThat(owned(q, "CREATE_INVOICE", invId)).isEqualTo(1);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = 'ten_a' and action = 'RECORD_PAYMENT' and details like ?", "%for invoice " + invId)).isEqualTo(1);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = 'ten_a' and action = 'CREATE_PATIENT' and actor_id = 'u-admin-ten_a'")).isGreaterThanOrEqualTo(1);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = 'ten_a' and (details ilike '%Synthetic Flow%' or details ilike '%Malaria%' or details ilike '%severe%')")).isZero();
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = 'ten_b'")).isZero();
        // D252 (W1: moved to the confirmed dispensing): each deduction is audited once, under the pharmacist's own identity; the consumer writes none
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = 'ten_a' and action = 'DISPENSE_INVENTORY' and entity_id = ? and actor_id = 'u-pharmacist-ten_a'", lotId)).isEqualTo(2);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = 'ten_a' and action = 'DISPENSE_INVENTORY' and entity_id = ? and actor_id = 'system:dispense'", lotId)).isZero();

        // ---- tenant B: nothing leaks, and every module answers 404 with its flag OFF ------------------------------------------------
        RequestPostProcessor bAdmin = login(B, "admin");
        for (String path : new String[] {"/api/v1/patient-access/patients/" + pid, "/api/v1/outpatient-clinical/encounters/" + rec.at("/encounter/id").asString(),
                "/api/v1/diagnostics/lab-orders/" + orderId, "/api/v1/revenue-cycle/invoices/" + invId, "/api/v1/orders-medication/stock-lots/" + lotId,
                "/api/v1/outpatient-clinical/follow-ups/" + followUpId, "/api/v1/patient-access/patients", "/api/v1/revenue-cycle/payments"}) {
            get(path, bAdmin).andExpect(status().isNotFound());
        }
        assertThat(owned("select count(*) from platform.outbox_events where tenant_id = 'ten_b'")).isZero();
        // even with the flag forced ON, RLS keeps A's rows out of B's reads
        OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('ten_b','api.patient_access',true) on conflict (tenant_id, flag) do update set enabled = true");
        try {
            JsonNode bPatients = json(get("/api/v1/patient-access/patients", bAdmin).andExpect(status().isOk()));
            assertThat(bPatients.get("items")).isEmpty();
            get("/api/v1/patient-access/patients/" + pid, bAdmin).andExpect(status().isNotFound());
        } finally {
            OWNER.update("delete from platform.tenant_feature_flags where tenant_id = 'ten_b' and flag = 'api.patient_access'");
        }

        // D252: archiving the patient (TypeScript DELETE_PATIENT) is audited and the chain still verifies
        post("/api/v1/patient-access/patients/" + pid + "/archive", admin, "{\"reason\":\"synthetic duplicate\"}", null).andExpect(status().is2xxSuccessful());
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = 'ten_a' and action = 'DELETE_PATIENT' and entity_id = ?", pid)).isEqualTo(1);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = 'ten_a' and details ilike '%synthetic duplicate%'")).isZero();   // free-text reason not copied
        assertThat(json(post("/api/v1/governance/audit-log-entries/verifications", admin, null, null).andExpect(status().isOk())).get("intact").asBoolean()).isTrue();
    }
}
