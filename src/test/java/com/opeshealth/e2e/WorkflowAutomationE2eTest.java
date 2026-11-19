package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.hospital_operations.application.BedDayService;
import com.opeshealth.hospital_operations.application.ChargePort;
import com.opeshealth.hospital_operations.application.WorkflowConsumer;
import com.opeshealth.hospital_operations.application.WorkflowJob;
import com.opeshealth.hospital_operations.application.WorkflowRepository;
import com.opeshealth.orders_medication.application.DispenseConsumer;
import com.opeshealth.orders_medication.application.DispenseJob;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/**
 * The clinic's real workflow without paper (D370-D389): register -> triage -> consult (prescription) + lab + imaging orders + admission request -> every desk sees its own work -> dispense deducts stock
 * -> administered treatment, lab result, imaging report and each night slept land on the patient's bill at the CLINIC-CONFIGURED tariff (a missing tariff is a flagged unpriced line) -> the cashier
 * queue closes when the bill is paid. Replays never double-charge or double-deduct; tenant B sees nothing; with the flag OFF nothing happens. All data is synthetic; the tariff figures below are
 * test fixtures the "clinic" configures through the API (the application itself ships none).
 */
class WorkflowAutomationE2eTest extends RxE2eBase {
    /** The workflow scenario runs in its own tenant so its events, charges and audit rows cannot disturb the other E2E classes' counts in the shared database. */
    static final String W = "ten_wf";

    static {
        OWNER.update("insert into platform.tenants (tenant_id, display_name) values ('ten_wf', 'Tenant WF') on conflict do nothing");
        enableClinicalGates("ten_wf");
        for (String f : MODULE_FLAGS) OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('ten_wf', ?, true) on conflict (tenant_id, flag) do update set enabled = true", f);
    }

    @Autowired WorkflowConsumer consumer;
    @Autowired WorkflowRepository workflowRepo;
    @Autowired ChargePort charges;
    @Autowired TenantScopedTransactions tx;
    @Autowired DispenseConsumer dispense;
    @Autowired TenantFeatureFlags flags;

    private final RequestPostProcessor admin = login(W, "admin");
    private final RequestPostProcessor clinician = login(W, "clinician");
    private final TenantContext system = new TenantContext(W, Set.of("*"), "system:workflow", Set.of(WorkflowConsumer.SYSTEM_ROLE), false);

    private String patient(String name, String key) throws Exception {
        return json(post("/api/v1/patient-access/patients", admin, "{\"facilityId\":\"fac_a\",\"fullName\":\"" + name + "\",\"age\":40,\"gender\":\"female\",\"phone\":\"+237600000202\",\"village\":\"Village A\",\"preferredLanguage\":\"fr\"}", key)
                .andExpect(status().isCreated())).get("id").asString();
    }

    private JsonNode queue(String queue, String patientId, RequestPostProcessor who) throws Exception {
        return json(get("/api/v1/hospital-operations/queues/" + queue + "?patientId=" + patientId, who).andExpect(status().isOk())).get("items");
    }

    private JsonNode queue(String queue, String patientId, String status) throws Exception {
        return json(get("/api/v1/hospital-operations/queues/" + queue + "?status=" + status + "&patientId=" + patientId, clinician).andExpect(status().isOk())).get("items");
    }

    private void tariff(String code, String name, String category, long price) throws Exception {
        post("/api/v1/revenue-cycle/tariff-prices", admin, "{\"category\":\"" + category + "\",\"minsanteTariffCode\":\"" + code + "\",\"name\":\"" + name + "\",\"standardPriceXaf\":" + price
                + ",\"cnpsCoPayPercentage\":0,\"subsidizedPriceXaf\":0,\"ledgerAccountCode\":\"7000\",\"ledgerAccountName\":\"Synthetic revenue\",\"isTaxExempt\":false}", "e2e-wf-t-" + code).andExpect(status().isAccepted());
        approveTariffDrafts(W, login(W, "admin", "u-checker-" + W));   // D1080: a second admin approves the proposal
    }

    private void catalogue(String kind, String code, String name, String tariff) throws Exception {
        post("/api/v1/revenue-cycle/catalogue-items", admin, "{\"kind\":\"" + kind + "\",\"code\":\"" + code + "\",\"name\":\"" + name + "\",\"tariffCode\":\"" + tariff + "\"}", "e2e-wf-c-" + code).andExpect(status().isCreated());
    }

    private JsonNode invoiceFor(String pid) throws Exception {
        JsonNode items = json(get("/api/v1/revenue-cycle/invoices?patientId=" + pid, admin).andExpect(status().isOk())).get("items");
        assertThat(items).hasSize(1);   // every charge went to ONE open invoice
        return items.get(0);
    }

    @Test
    void registerToBillWithoutPaper() throws Exception {
        // ---- the clinic configures its own tariffs and catalogue (nothing is seeded) -----------------------------------------------
        tariff("WF-LAB-FBC", "Full blood count tariff", "laboratory", 3500);
        tariff("WF-MED-ACT", "Antimalarial strip tariff", "pharmacy", 1200);
        tariff("WF-SVC-DRESS", "Wound dressing tariff", "procedure", 2000);
        tariff("WF-BED-GEN", "General ward bed-day tariff", "inpatient_bed", 10000);
        tariff("WF-CONS", "Consultation tariff", "consultation", 1500);
        catalogue("lab_test", "FBC", "FBC", "WF-LAB-FBC");
        catalogue("medication", "WF-ACT", "WF Synthetic ACT", "WF-MED-ACT");
        catalogue("service", "DRESS", "Wound dressing", "WF-SVC-DRESS");
        catalogue("bed", "general", "General ward bed", "WF-BED-GEN");
        catalogue("service", "consultation", "Consultation", "WF-CONS");
        // (no catalogue/tariff for ultrasound: that charge must come out flagged unpriced)

        // ---- 1. registration -> triage queue -----------------------------------------------------------------------------------------
        String pid = patient("Workflow Patient", "e2e-wf-p1");
        String pid2 = patient("Workflow Stayer", "e2e-wf-p2");
        TenantContext sys = system;
        consumer.drain(sys, 1000, true);
        JsonNode triage = queue("triage", pid, clinician);
        assertThat(triage).hasSize(1);
        assertThat(triage.get(0).get("patientName").asString()).isEqualTo("Workflow Patient");
        assertThat(triage.get(0).get("status").asString()).isEqualTo("open");
        String triageItem = triage.get(0).get("id").asString();

        // ---- 2. triage nurse records vitals -> triage item closes, doctor queue gets the patient ------------------------------------
        String lotId = json(post("/api/v1/orders-medication/stock-lots", clinician, "{\"facilityId\":\"fac_a\",\"name\":\"WF Synthetic ACT\",\"genericName\":\"g\",\"category\":\"antimalarial\",\"form\":\"tablet\",\"unit\":\"strips\","
                + "\"quantity\":40,\"minThreshold\":10,\"batchNumber\":\"B-WF\",\"expiryDate\":\"2031-01-01\"}", "e2e-wf-lot").andExpect(status().isCreated())).get("id").asString();
        JsonNode visit = json(post("/api/v1/outpatient-clinical/preconsults", clinician, "{\"patientId\":\"" + pid + "\",\"reasonForVisit\":\"Fever\",\"symptoms\":[\"fever\"],\"durationValue\":2,\"durationUnit\":\"days\","
                + "\"tookPriorMedication\":false,\"painScore\":3,\"vitals\":{\"heartRate\":72,\"temperatureC\":38.5}}", "e2e-wf-tri").andExpect(status().isCreated()));
        String visitId = visit.at("/preconsult/id").asString();
        consumer.drain(sys, 1000, true);
        assertThat(queue("triage", pid, "open")).isEmpty();
        assertThat(queue("triage", pid, "done")).hasSize(1);
        assertThat(queue("doctor", pid, "open")).hasSize(1);

        // ---- 3. the doctor consults: prescription + lab + imaging + admission request ------------------------------------------------
        post("/api/v1/outpatient-clinical/encounters", clinician, "{\"patientId\":\"" + pid + "\",\"preconsultId\":\"" + visitId + "\",\"clinicianName\":\"Dr. Synthetic\",\"clinicianRole\":\"doctor\","
                + "\"chiefComplaint\":\"Fever\",\"examinationNotes\":\"ok\",\"primaryDiagnosis\":\"Malaria\",\"followUpRequired\":false,\"vitals\":{\"temperatureC\":38.2},\"labTests\":[],"
                + "\"prescriptions\":[{\"medicationId\":\"" + lotId + "\",\"medicationName\":\"WF Synthetic ACT\",\"dosage\":\"4 tabs\",\"frequency\":\"BD\",\"durationDays\":3,\"quantityDispensed\":24,\"instructions\":\"with food\"}]}",
                "e2e-wf-enc").andExpect(status().isCreated());
        String wfEnc = OWNER.queryForObject("select id from outpatient_clinical.encounter where tenant_id = 'ten_wf' and patient_id = ?", String.class, pid);
        verifiedOrder("ten_wf", wfEnc, lotId, 24);                            // W1: the worklist dispenses only through a pharmacist-verified order
        String labId = json(post("/api/v1/diagnostics/lab-orders", clinician, "{\"patientId\":\"" + pid + "\",\"testCategory\":\"hematology\",\"testName\":\"FBC\",\"specimenType\":\"blood\",\"urgency\":\"urgent\"}", "e2e-wf-lab")
                .andExpect(status().isCreated())).get("id").asString();
        String radId = json(post("/api/v1/diagnostics/radiology-studies", clinician, "{\"patientId\":\"" + pid + "\",\"studyType\":\"ultrasound\",\"bodyPart\":\"abdomen\"}", "e2e-wf-rad").andExpect(status().isCreated())).get("id").asString();
        json(post("/api/v1/hospital-operations/admission-requests", clinician, "{\"patientId\":\"" + pid + "\",\"provisionalDiagnosis\":\"Severe malaria\",\"wardCategory\":\"general\"}", "e2e-wf-admreq").andExpect(status().isCreated()));
        consumer.drain(sys, 1000, true);

        // ---- 4. every desk sees its own work -------------------------------------------------------------------------------------------
        assertThat(queue("doctor", pid, "open")).isEmpty();                   // the consultation is done
        JsonNode pharmacy = queue("pharmacy", pid, clinician);
        assertThat(pharmacy).hasSize(1);
        assertThat(pharmacy.get(0).get("quantity").asInt()).isEqualTo(24);
        assertThat(pharmacy.get(0).get("title").asString()).contains("WF Synthetic ACT");
        assertThat(queue("lab", pid, clinician)).hasSize(1);
        assertThat(queue("lab", pid, clinician).get(0).get("priority").asString()).isEqualTo("urgent");
        assertThat(queue("imaging", pid, clinician)).hasSize(1);
        assertThat(queue("admission", pid, clinician)).hasSize(1);
        String rxItem = pharmacy.get(0).get("id").asString();

        // ---- 5. stock is NOT deducted at consult time in workflow mode (flag ON): the dispense consumer consumes the event without deducting ---
        new DispenseJob(dispense, flags, 100).run(sys);
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lotId, clinician)).get("stockQuantity").asInt()).isEqualTo(40);

        // ---- 6. pharmacy dispenses -> stock deducts, charge posted, item done; replay changes nothing --------------------------------
        JsonNode d1 = json(post("/api/v1/hospital-operations/worklist-items/" + rxItem + "/dispense", login("ten_wf", "pharmacist"), null, null).andExpect(status().isOk()));
        assertThat(d1.get("deducted").asInt()).isEqualTo(24);
        assertThat(d1.get("item").get("status").asString()).isEqualTo("done");
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lotId, clinician)).get("stockQuantity").asInt()).isEqualTo(16);
        JsonNode d2 = json(post("/api/v1/hospital-operations/worklist-items/" + rxItem + "/dispense", login("ten_wf", "pharmacist"), null, null).andExpect(status().isOk()));
        assertThat(d2.get("replay").asBoolean()).isTrue();
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lotId, clinician)).get("stockQuantity").asInt()).isEqualTo(16);
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lotId + "/movements", clinician)).get("items")).hasSize(2);   // receipt + ONE dispense
        assertThat(queue("pharmacy", pid, "open")).isEmpty();

        // ---- 7. lab result and imaging report -> items done, charges (lab priced from the clinic tariff, ultrasound flagged unpriced) -----
        post("/api/v1/diagnostics/lab-orders/" + labId + "/specimen", clinician, "{\"specimenStatus\":\"collected\",\"note\":\"ok\"}", null).andExpect(status().isOk());
        post("/api/v1/diagnostics/lab-orders/" + labId + "/results", clinician, "{\"results\":[{\"parameter\":\"Hb\",\"value\":\"12\",\"unit\":\"g/dL\",\"referenceRange\":\"12-16\",\"flag\":\"normal\"}],\"interpretation\":\"ok\"}", null).andExpect(status().isOk());
        post("/api/v1/diagnostics/radiology-studies/" + radId + "/complete", clinician, "{\"findings\":\"clear\",\"interpretation\":\"normal\"}", null).andExpect(status().isOk());
        // ---- 8. a treatment is administered -> charged at the clinic tariff; same key replays add nothing -------------------------------
        String adm = "{\"patientId\":\"" + pid + "\",\"kind\":\"procedure\",\"itemRef\":\"DRESS\",\"description\":\"Dressing of left leg wound\",\"quantity\":1}";
        JsonNode a1 = json(post("/api/v1/hospital-operations/administrations", clinician, adm, "e2e-wf-adm").andExpect(status().isCreated()));
        assertThat(a1.get("unpriced").asBoolean()).isFalse();
        JsonNode a2 = json(post("/api/v1/hospital-operations/administrations", clinician, adm, "e2e-wf-adm").andExpect(status().isCreated()));
        assertThat(a2.get("id").asString()).isEqualTo(a1.get("id").asString());
        assertThat(a2.get("replay").asBoolean()).isTrue();
        post("/api/v1/hospital-operations/administrations", clinician, adm.replace("\"quantity\":1", "\"quantity\":2"), "e2e-wf-adm").andExpect(status().isConflict());   // same key, different request
        consumer.drain(sys, 1000, true);
        assertThat(queue("lab", pid, "open")).isEmpty();
        assertThat(queue("imaging", pid, "open")).isEmpty();

        // ---- 9. admission: the admission request closes, the stay opens; each night slept is charged once ------------------------------
        String ward = json(post("/api/v1/inpatient-acute/wards", admin, "{\"facilityId\":\"fac_a\",\"name\":\"WF Ward\",\"category\":\"general\",\"capacity\":4}", null).andExpect(status().isCreated())).get("id").asString();
        String bed1 = json(post("/api/v1/inpatient-acute/wards/" + ward + "/beds", admin, "{\"label\":\"WF-01\"}", null).andExpect(status().isCreated())).get("id").asString();
        String bed2 = json(post("/api/v1/inpatient-acute/wards/" + ward + "/beds", admin, "{\"label\":\"WF-02\"}", null).andExpect(status().isCreated())).get("id").asString();
        String admId = json(post("/api/v1/inpatient-acute/admissions", clinician, "{\"patientId\":\"" + pid + "\",\"bedId\":\"" + bed1 + "\",\"provisionalDiagnosis\":\"Severe malaria\"}", "e2e-wf-adm1").andExpect(status().isCreated())).get("id").asString();
        String adm2 = json(post("/api/v1/inpatient-acute/admissions", clinician, "{\"patientId\":\"" + pid2 + "\",\"bedId\":\"" + bed2 + "\",\"provisionalDiagnosis\":\"Observation\"}", "e2e-wf-adm2").andExpect(status().isCreated())).get("id").asString();
        post("/api/v1/inpatient-acute/admissions/" + adm2 + "/discharge", clinician, "{\"summary\":\"same day\"}", null).andExpect(status().isOk());
        consumer.drain(sys, 1000, true);
        assertThat(queue("admission", pid, "open")).isEmpty();
        assertThat(owned("select count(*) from hospital_operations.inpatient_stay where tenant_id = 'ten_wf' and admission_id in (?, ?)", admId, adm2)).isEqualTo(2);
        // the job on a clock 3 nights after admission: nights D, D+1, D+2 for the admitted patient; the same-day discharge costs ONE night (TypeScript min 1)
        Clock later = Clock.fixed(Instant.now().plus(3, ChronoUnit.DAYS), ZoneOffset.UTC);
        BedDayService job = new BedDayService(tx, workflowRepo, charges, later, ZoneOffset.UTC);
        assertThat(job.run(sys, 1000)).isGreaterThanOrEqualTo(4);   // tenant-wide: admissions of other E2E classes in the shared database are charged too
        assertThat(job.run(sys, 1000)).isZero();                // idempotent: a second run the same night charges nothing
        assertThat(job.run(sys, 1000)).isZero();
        assertThat(owned("select count(*) from hospital_operations.bed_day_charge where tenant_id = 'ten_wf' and admission_id = ?", admId)).isEqualTo(3);
        assertThat(owned("select count(*) from hospital_operations.bed_day_charge where tenant_id = 'ten_wf' and admission_id = ?", adm2)).isEqualTo(1);

        // ---- 10. the invoice total is exactly the sum of the configured prices (+ a flagged unpriced line) -------------------------------
        JsonNode inv = invoiceFor(pid);
        // consultation 1500 (server-posted on the encounter event, F6) + 24 strips x 1200 + FBC 3500 + ultrasound (unpriced = 0) + dressing 2000 + 3 bed-days x 10000
        long expected = 1500 + 24L * 1200 + 3500 + 2000 + 3L * 10000;
        assertThat(inv.get("totalAmount").asLong()).isEqualTo(expected).isEqualTo(65800);
        assertThat(inv.get("balanceDue").asLong()).isEqualTo(expected);
        assertThat(inv.get("status").asString()).isEqualTo("unpaid");
        assertThat(inv.get("lines")).hasSize(8);
        assertThat(owned("select count(*) from revenue_cycle.charge_posting where tenant_id = 'ten_wf' and source_key = ?", "consult:" + wfEnc)).isEqualTo(1);   // exactly one consultation charge per encounter
        long unpriced = 0;
        for (JsonNode l : inv.get("lines")) if (l.get("unpriced").asBoolean()) { unpriced++; assertThat(l.get("unitPrice").asLong()).isZero(); assertThat(l.get("description").asString()).containsIgnoringCase("ultrasound"); }
        assertThat(unpriced).isEqualTo(1);
        assertThat(invoiceFor(pid2).get("totalAmount").asLong()).isEqualTo(10000);

        // ---- 11. replay / idempotency: re-reading every event from the start changes nothing ------------------------------------------
        consumer.drain(sys, 1000, true);   // consume the charge.posted events of the bed-days so far
        int items = owned("select count(*) from hospital_operations.worklist_item where tenant_id = 'ten_wf' and patient_id in (?, ?)", pid, pid2);
        int lines = owned("select count(*) from revenue_cycle.invoice_line where tenant_id = 'ten_wf' and invoice_id = ?", inv.get("id").asString());
        OWNER.update("delete from hospital_operations.consumer_offset where tenant_id = 'ten_wf'");
        assertThat(consumer.drain(sys, 1000, true).events()).isZero();                                  // processed table stops the replay
        OWNER.update("delete from hospital_operations.processed_event where tenant_id = 'ten_wf'");      // even with that gone: item dedupe keys + unique charge keys hold
        OWNER.update("delete from hospital_operations.consumer_offset where tenant_id = 'ten_wf'");
        consumer.drain(sys, 1000, true);
        assertThat(owned("select count(*) from hospital_operations.worklist_item where tenant_id = 'ten_wf' and patient_id in (?, ?)", pid, pid2)).isEqualTo(items);
        assertThat(owned("select count(*) from revenue_cycle.invoice_line where tenant_id = 'ten_wf' and invoice_id = ?", inv.get("id").asString())).isEqualTo(lines);
        assertThat(invoiceFor(pid).get("totalAmount").asLong()).isEqualTo(expected);
        assertThat(owned("select count(*) from orders_medication.stock_movement where tenant_id = 'ten_wf' and lot_id = ? and kind = 'dispense'", lotId)).isEqualTo(1);
        // replayed workflow items stay closed (a replay never reopens a done item)
        assertThat(queue("lab", pid, "open")).isEmpty();
        assertThat(queue("pharmacy", pid, "open")).isEmpty();

        // ---- 12. cashier: the open bill is in the cashier queue until it is paid -----------------------------------------------------
        assertThat(queue("cashier", pid, "open")).hasSize(1);
        post("/api/v1/revenue-cycle/invoices/" + inv.get("id").asString() + "/payments", admin, "{\"amount\":" + expected + ",\"method\":\"cash\"}", "e2e-wf-pay").andExpect(status().isCreated());
        consumer.drain(sys, 1000, true);
        assertThat(queue("cashier", pid, "open")).isEmpty();
        assertThat(queue("cashier", pid, "done")).hasSize(1);
        // a paid invoice is never reopened: a new charge opens a NEW invoice
        json(post("/api/v1/hospital-operations/administrations", clinician, adm, "e2e-wf-adm-again").andExpect(status().isCreated()));
        assertThat(json(get("/api/v1/revenue-cycle/invoices?patientId=" + pid, admin)).get("items")).hasSize(2);

        // facility isolation inside the tenant: a clinician allowed only another facility sees none of fac_a's queues and cannot act on its items
        org.springframework.security.oauth2.jwt.Jwt other = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("t").header("alg", "none").subject("u-other-fac").claim("tenant_id", W)
                .claim("realm_access", java.util.Map.of("roles", java.util.List.of("clinician"))).claim("allowed_facility_ids", java.util.List.of("fac_zzz")).build();
        RequestPostProcessor otherFacility = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication(
                new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(other, com.opeshealth.platform.infrastructure.security.KeycloakJwtConverter.authorities(other)));
        assertThat(json(get("/api/v1/hospital-operations/queues/pharmacy?status=done", otherFacility).andExpect(status().isOk())).get("items")).isEmpty();
        assertThat(json(get("/api/v1/hospital-operations/queues/pharmacy?status=done", clinician).andExpect(status().isOk())).get("items").size()).isGreaterThanOrEqualTo(1);
        post("/api/v1/hospital-operations/worklist-items/" + rxItem + "/complete", otherFacility, null, null).andExpect(status().isForbidden());
        // role gate: a patient-role token cannot read queues
        get("/api/v1/hospital-operations/queues/lab", login(W, "patient")).andExpect(status().isForbidden());

        // ---- 13. audit entries exist for the automatic business steps, PHI-free -------------------------------------------------------
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = 'ten_wf' and action = 'DISPENSE_INVENTORY' and entity_id = ?", lotId)).isEqualTo(1);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = 'ten_wf' and action = 'CREATE_INVOICE' and details like 'Charge line%'")).isGreaterThanOrEqualTo(5);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = 'ten_wf' and (details ilike '%Workflow Patient%' or details ilike '%Malaria%')")).isZero();
        assertThat(json(post("/api/v1/governance/audit-log-entries/verifications", admin, null, null).andExpect(status().isOk())).get("intact").asBoolean()).isTrue();

        // ---- 14. tenant B sees nothing, and every endpoint is 404 with the flag OFF --------------------------------------------------------
        RequestPostProcessor bAdmin = login(B, "admin");
        get("/api/v1/hospital-operations/queues/pharmacy", bAdmin).andExpect(status().isNotFound());
        post("/api/v1/hospital-operations/worklist-items/" + rxItem + "/dispense", bAdmin, null, null).andExpect(status().isNotFound());
        get("/api/v1/revenue-cycle/catalogue-items", bAdmin).andExpect(status().isNotFound());
        OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('ten_b','api.hospital_operations',true) on conflict (tenant_id, flag) do update set enabled = true");
        try {
            for (String q : new String[] {"triage", "doctor", "pharmacy", "lab", "imaging", "admission", "cashier"}) assertThat(json(get("/api/v1/hospital-operations/queues/" + q, bAdmin).andExpect(status().isOk())).get("items")).isEmpty();
            post("/api/v1/hospital-operations/worklist-items/" + rxItem + "/dispense", login(B, "pharmacist"), null, null).andExpect(status().isNotFound());   // RLS hides A's item
        } finally {
            OWNER.update("delete from hospital_operations.consumer_offset where tenant_id = 'ten_b'");
            OWNER.update("delete from platform.tenant_feature_flags where tenant_id = 'ten_b' and flag = 'api.hospital_operations'");
        }
        assertThat(owned("select count(*) from hospital_operations.worklist_item where tenant_id = 'ten_b'")).isZero();
        assertThat(owned("select count(*) from revenue_cycle.charge_posting where tenant_id = 'ten_b'")).isZero();
    }

    @Test
    void withTheFlagOffNothingIsAutomatedAndTheConsultationNeverDeductsStock() throws Exception {
        // a tenant-A patient registered while the flag is OFF produces no worklist item, and the workflow job does nothing
        OWNER.update("update platform.tenant_feature_flags set enabled = false where tenant_id = 'ten_wf' and flag = 'api.hospital_operations'");
        try {
            String pid = patient("Flag Off Patient", "e2e-wf-off");
            WorkflowJob job = new WorkflowJob(consumer, new BedDayService(tx, workflowRepo, charges, Clock.systemUTC(), ZoneOffset.UTC), flags, 100);
            assertThat(job.run(system)).isZero();
            get("/api/v1/hospital-operations/queues/triage", admin).andExpect(status().isNotFound());
            post("/api/v1/hospital-operations/check-ins", clinician, "{\"patientId\":\"" + pid + "\"}", "e2e-wf-off-ci").andExpect(status().isNotFound());
            assertThat(owned("select count(*) from hospital_operations.worklist_item where tenant_id = 'ten_wf' and patient_id = ?", pid)).isZero();
            // W1 (D1017): even with the workflow flag OFF the encounter never deducts stock (the old TypeScript deduction at consultation time was removed)
            String lotId = json(post("/api/v1/orders-medication/stock-lots", clinician, "{\"facilityId\":\"fac_a\",\"name\":\"Off ACT\",\"genericName\":\"g\",\"category\":\"antimalarial\",\"form\":\"tablet\",\"unit\":\"strips\","
                    + "\"quantity\":10,\"minThreshold\":2,\"batchNumber\":\"B-OFF\",\"expiryDate\":\"2031-01-01\"}", "e2e-wf-off-lot").andExpect(status().isCreated())).get("id").asString();
            post("/api/v1/outpatient-clinical/encounters", clinician, "{\"patientId\":\"" + pid + "\",\"clinicianName\":\"Dr. S\",\"clinicianRole\":\"doctor\",\"chiefComplaint\":\"c\",\"examinationNotes\":\"ok\",\"primaryDiagnosis\":\"d\","
                    + "\"followUpRequired\":false,\"vitals\":{\"temperatureC\":37.0},\"labTests\":[],\"prescriptions\":[{\"medicationId\":\"" + lotId + "\",\"medicationName\":\"Off ACT\",\"dosage\":\"1\",\"frequency\":\"OD\",\"durationDays\":1,"
                    + "\"quantityDispensed\":4,\"instructions\":\"x\"}]}", "e2e-wf-off-enc").andExpect(status().isCreated());
            new DispenseJob(dispense, flags, 100).run(system);
            assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lotId, clinician)).get("stockQuantity").asInt()).isEqualTo(10);
            assertThat(owned("select count(*) from hospital_operations.worklist_item where tenant_id = 'ten_wf' and patient_id = ?", pid)).isZero();
        } finally {
            OWNER.update("update platform.tenant_feature_flags set enabled = true where tenant_id = 'ten_wf' and flag = 'api.hospital_operations'");
        }
    }
}
