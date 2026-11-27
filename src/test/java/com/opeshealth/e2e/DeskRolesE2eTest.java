package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.hospital_operations.application.WorkflowConsumer;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/**
 * Desk login roles (D760-D766) over real HTTP, real security chain, PostgreSQL as the NOBYPASSRLS role, in a tenant of its own (ten_desk): triage nurse, pharmacist, cashier, lab technician and
 * radiographer each reach ONLY their own desk (queue, items and the actions on them) and are refused everywhere else; the cashier prices an unpriced invoice line (audited, idempotent, whole XAF,
 * refused on a paid invoice); the bed check-in admits through inpatient_acute; the catalogue import dry run writes nothing; a tenant admin grants the desk roles through the membership endpoint and
 * can never grant the platform, partner, research or patient roles. All data is synthetic; no tariff is configured, so every automatic charge is an UNPRICED line.
 */
class DeskRolesE2eTest extends RxE2eBase {
    static final String T = "ten_desk";
    static final List<String> QUEUES = List.of("triage", "doctor", "pharmacy", "lab", "imaging", "admission", "cashier");
    static final Map<String, String> OWN_QUEUE = Map.of("triage_nurse", "triage", "pharmacist", "pharmacy", "cashier", "cashier", "lab_technician", "lab", "radiographer", "imaging");

    static {
        OWNER.update("insert into platform.tenants (tenant_id, display_name) values ('ten_desk', 'Tenant Desk') on conflict do nothing");
        enableClinicalGates("ten_desk");
        for (String f : MODULE_FLAGS) OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('ten_desk', ?, true) on conflict (tenant_id, flag) do update set enabled = true", f);
    }

    @Autowired WorkflowConsumer consumer;
    @Autowired TenantScopedTransactions tx;

    private final RequestPostProcessor admin = login(T, "admin");
    private final RequestPostProcessor clinician = login(T, "clinician");
    private final TenantContext system = new TenantContext(T, Set.of("*"), "system:workflow", Set.of(WorkflowConsumer.SYSTEM_ROLE), false);
    private static int seq;

    private static synchronized String key(String p) { return "desk-" + p + "-" + (++seq); }

    private String patient(String name) throws Exception {
        return json(post("/api/v1/patient-access/patients", admin, "{\"facilityId\":\"fac_a\",\"fullName\":\"" + name + "\",\"age\":41,\"gender\":\"female\",\"phone\":\"+237600000303\",\"village\":\"Village D\",\"preferredLanguage\":\"fr\"}", key("p"))
                .andExpect(status().isCreated())).get("id").asString();
    }

    private void drain() { consumer.drain(system, 1000, true); }

    private JsonNode items(String queue, String pid, RequestPostProcessor who) throws Exception {
        return json(get("/api/v1/hospital-operations/queues/" + queue + "?patientId=" + pid, who).andExpect(status().isOk())).get("items");
    }

    private String lot(int qty) throws Exception {
        return json(post("/api/v1/orders-medication/stock-lots", clinician, "{\"facilityId\":\"fac_a\",\"name\":\"Desk ACT\",\"genericName\":\"g\",\"category\":\"antimalarial\",\"form\":\"tablet\",\"unit\":\"strips\",\"quantity\":" + qty
                + ",\"minThreshold\":1,\"batchNumber\":\"B-DESK\",\"expiryDate\":\"2031-01-01\"}", key("lot")).andExpect(status().isCreated())).get("id").asString();
    }

    /** Doctor's consultation: a prescription (pharmacy item), a lab order, a radiology study and an admission request; one unpriced service charge (cashier item). */
    private record Journey(String pid, String lotId, String labId, String radId) {}

    private Journey journey(String name, int stock) throws Exception {
        String pid = patient(name);
        String lotId = lot(stock);
        drain();
        JsonNode visit = json(post("/api/v1/outpatient-clinical/preconsults", clinician, "{\"patientId\":\"" + pid + "\",\"reasonForVisit\":\"Fever\",\"symptoms\":[\"fever\"],\"durationValue\":2,\"durationUnit\":\"days\","
                + "\"tookPriorMedication\":false,\"painScore\":3,\"vitals\":{\"heartRate\":72,\"temperatureC\":38.5}}", key("tri")).andExpect(status().isCreated()));
        post("/api/v1/outpatient-clinical/encounters", clinician, "{\"patientId\":\"" + pid + "\",\"preconsultId\":\"" + visit.at("/preconsult/id").asString() + "\",\"clinicianName\":\"Dr. Synthetic\",\"clinicianRole\":\"doctor\","
                + "\"chiefComplaint\":\"Fever\",\"examinationNotes\":\"ok\",\"primaryDiagnosis\":\"Malaria\",\"followUpRequired\":false,\"vitals\":{\"temperatureC\":38.2},\"labTests\":[],"
                + "\"prescriptions\":[{\"medicationId\":\"" + lotId + "\",\"medicationName\":\"Desk ACT\",\"dosage\":\"4 tabs\",\"frequency\":\"BD\",\"durationDays\":3,\"quantityDispensed\":24,\"instructions\":\"with food\"}]}", key("enc")).andExpect(status().isCreated());
        String encId = OWNER.queryForObject("select id from outpatient_clinical.encounter where tenant_id = ? and patient_id = ?", String.class, T, pid);
        verifiedOrder(T, encId, lotId, 24);                                   // W1: the worklist dispenses only through a pharmacist-verified order
        String labId = json(post("/api/v1/diagnostics/lab-orders", clinician, "{\"patientId\":\"" + pid + "\",\"testCategory\":\"hematology\",\"testName\":\"FBC\",\"specimenType\":\"blood\",\"urgency\":\"urgent\"}", key("lab")).andExpect(status().isCreated())).get("id").asString();
        String radId = json(post("/api/v1/diagnostics/radiology-studies", clinician, "{\"patientId\":\"" + pid + "\",\"studyType\":\"ultrasound\",\"bodyPart\":\"abdomen\"}", key("rad")).andExpect(status().isCreated())).get("id").asString();
        post("/api/v1/hospital-operations/admission-requests", clinician, "{\"patientId\":\"" + pid + "\",\"provisionalDiagnosis\":\"Severe malaria\",\"wardCategory\":\"general\"}", key("adm")).andExpect(status().isCreated());
        post("/api/v1/hospital-operations/administrations", clinician, "{\"patientId\":\"" + pid + "\",\"kind\":\"service\",\"itemRef\":\"DESK-SVC\",\"description\":\"Desk service\",\"quantity\":2}", key("svc")).andExpect(status().isCreated());
        drain();
        return new Journey(pid, lotId, labId, radId);
    }

    /** The patient's item of the queue: the open one, or (triage and doctor items close as the visit proceeds) the done one. */
    private String itemOf(String queue, String pid) throws Exception {
        JsonNode l = items(queue, pid, clinician);
        if (l.isEmpty()) l = json(get("/api/v1/hospital-operations/queues/" + queue + "?status=done&patientId=" + pid, clinician).andExpect(status().isOk())).get("items");
        assertThat(l).as(queue + " item of " + pid).hasSize(1);
        return l.get(0).get("id").asString();
    }

    private static final String NOT_OWN = "role not permitted for this queue";

    // ------------------------------------------------------------------------------------------------------------------------------------------
    @Test
    void eachDeskSeesOnlyItsOwnQueueAndItsOwnItemsAndNothingElseOfTheWorkflow() throws Exception {
        Journey j = journey("Desk Queue Patient", 500);
        Map<String, String> item = new java.util.LinkedHashMap<>();
        for (String q : QUEUES) item.put(q, itemOf(q, j.pid()));
        for (var desk : OWN_QUEUE.entrySet()) {
            RequestPostProcessor who = login(T, desk.getKey());
            for (String q : QUEUES) {
                boolean own = q.equals(desk.getValue());
                var queue = get("/api/v1/hospital-operations/queues/" + q + "?patientId=" + j.pid(), who);
                var one = get("/api/v1/hospital-operations/worklist-items/" + item.get(q), who);
                if (own) {
                    queue.andExpect(status().isOk());
                    assertThat(json(one.andExpect(status().isOk())).get("queue").asString()).isEqualTo(q);
                } else {
                    assertThat(queue.andExpect(status().isForbidden()).andReturn().getResponse().getContentAsString()).contains(NOT_OWN);
                    assertThat(one.andExpect(status().isForbidden()).andReturn().getResponse().getContentAsString()).contains(NOT_OWN).doesNotContain(j.pid()).doesNotContain("Desk Queue Patient");
                    // acting on another desk's item: refused, nothing changes
                    post("/api/v1/hospital-operations/worklist-items/" + item.get(q) + "/complete", who, null, null).andExpect(status().isForbidden());
                    post("/api/v1/hospital-operations/worklist-items/" + item.get(q) + "/dispense", who, null, null).andExpect(status().isForbidden());
                }
            }
            // an unknown queue name is 404 for a desk role (after the role gate), 403 for a role without any desk
            get("/api/v1/hospital-operations/queues/nonsense", who).andExpect(status().isNotFound());
        }
        for (String q : QUEUES) assertThat(owned("select count(*) from hospital_operations.worklist_item where tenant_id = ? and patient_id = ? and queue = ? and status = ?", T, j.pid(), q, q.equals("triage") || q.equals("doctor") ? "done" : "open")).as(q + " unchanged").isEqualTo(1);
        // the roles that must stay denied everywhere
        for (String r : List.of("patient", "fhir_partner", "research_officer"))
            for (String q : QUEUES) get("/api/v1/hospital-operations/queues/" + q, login(T, r)).andExpect(status().isForbidden());
        get("/api/v1/hospital-operations/queues/nonsense", login(T, "patient")).andExpect(status().isForbidden());   // role BEFORE the path is interpreted
    }

    @Test
    void thePharmacistDispensesFromThePharmacyQueueOnly() throws Exception {
        Journey j = journey("Desk Rx Patient", 500);
        RequestPostProcessor ph = login(T, "pharmacist");
        JsonNode rx = items("pharmacy", j.pid(), ph);
        assertThat(rx).hasSize(1);
        String rxItem = rx.get(0).get("id").asString();
        JsonNode d = json(post("/api/v1/hospital-operations/worklist-items/" + rxItem + "/dispense", ph, null, null).andExpect(status().isOk()));
        assertThat(d.get("deducted").asInt()).isEqualTo(24);
        assertThat(d.get("item").get("status").asString()).isEqualTo("done");
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + j.lotId(), clinician)).get("stockQuantity").asInt()).isEqualTo(476);
        assertThat(json(post("/api/v1/hospital-operations/worklist-items/" + rxItem + "/dispense", ph, null, null).andExpect(status().isOk())).get("replay").asBoolean()).isTrue();
        assertThat(owned("select count(*) from orders_medication.stock_movement where tenant_id = ? and lot_id = ? and kind = 'dispense'", T, j.lotId())).isEqualTo(1);   // ONE dispense
        assertThat(owned("select count(*) from revenue_cycle.invoice_line l join revenue_cycle.invoice i on i.tenant_id = l.tenant_id and i.id = l.invoice_id where i.tenant_id = ? and i.patient_id = ? and l.category = 'pharmacy' and l.quantity = 24 and l.unpriced", T, j.pid())).isEqualTo(1);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ? and action = 'DISPENSE_INVENTORY' and actor_id = ?", T, "u-pharmacist-" + T)).isEqualTo(2);   // the stock movement and the prescription dispensing (W1)
        // not another desk's item, not the doctor's actions, not stock, patients, billing, lab
        post("/api/v1/hospital-operations/worklist-items/" + itemOf("lab", j.pid()) + "/dispense", ph, null, null).andExpect(status().isForbidden());
        for (String url : List.of("/api/v1/revenue-cycle/invoices", "/api/v1/diagnostics/lab-orders", "/api/v1/outpatient-clinical/preconsults", "/api/v1/inpatient-acute/admissions"))
            get(url, ph).andExpect(status().isForbidden());
        // pharmacy audit (X1, X2): stock, the patient directory, the catalogue and prices are pharmacy work now (read); a pharmacy item can be closed by hand (here: already done, idempotent)
        for (String url : List.of("/api/v1/orders-medication/stock-lots", "/api/v1/orders-medication/stock-summaries/current", "/api/v1/patient-access/patients", "/api/v1/revenue-cycle/catalogue-items", "/api/v1/revenue-cycle/tariff-prices"))
            get(url, ph).andExpect(status().isOk());
        assertThat(json(post("/api/v1/hospital-operations/worklist-items/" + rxItem + "/complete", ph, null, null).andExpect(status().isOk())).get("status").asString()).isEqualTo("done");
        post("/api/v1/hospital-operations/worklist-items/" + itemOf("lab", j.pid()) + "/complete", ph, null, null).andExpect(status().isForbidden());
        post("/api/v1/hospital-operations/check-ins", ph, "{\"patientId\":\"" + j.pid() + "\"}", key("ci")).andExpect(status().isForbidden());
        post("/api/v1/hospital-operations/administrations", ph, "{\"patientId\":\"" + j.pid() + "\",\"kind\":\"service\",\"itemRef\":\"X\",\"quantity\":1}", key("ad")).andExpect(status().isForbidden());
        JsonNode received = json(post("/api/v1/orders-medication/stock-lots", ph, "{\"facilityId\":\"fac_a\",\"name\":\"X\",\"genericName\":\"g\",\"category\":\"parapharmacy\",\"form\":\"tablet\",\"unit\":\"strips\",\"quantity\":5,\"minThreshold\":1,\"batchNumber\":\"B\",\"expiryDate\":\"2031-01-01\",\"supplierName\":\"Laborex\",\"supplierReference\":\"BL-9\",\"unitCostXaf\":100,\"sellingPriceXaf\":150}", key("sl")).andExpect(status().isCreated()));
        assertThat(received.get("sellingPriceXaf").asLong()).isEqualTo(150);
        assertThat(received.get("supplierReference").asString()).isEqualTo("BL-9");
        post("/api/v1/orders-medication/stock-lots/" + received.get("id").asString() + "/decrements", ph, "{\"quantity\":1}", key("dec")).andExpect(status().isForbidden());
    }

    @Test
    void theTriageNurseChecksPatientsInAndCompletesTriageButNothingElse() throws Exception {
        Journey j = journey("Desk Triage Patient", 100);
        RequestPostProcessor tn = login(T, "triage_nurse");
        String k = key("ci");
        JsonNode c1 = json(post("/api/v1/hospital-operations/check-ins", tn, "{\"patientId\":\"" + j.pid() + "\"}", k).andExpect(status().isCreated()));
        assertThat(c1.get("queue").asString()).isEqualTo("triage");
        assertThat(json(post("/api/v1/hospital-operations/check-ins", tn, "{\"patientId\":\"" + j.pid() + "\"}", k).andExpect(status().isCreated())).get("id").asString()).isEqualTo(c1.get("id").asString());   // same key, same item
        assertThat(items("triage", j.pid(), tn).size()).isGreaterThanOrEqualTo(1);
        // completes triage items (own queue) ...
        assertThat(json(post("/api/v1/hospital-operations/worklist-items/" + c1.get("id").asString() + "/complete", tn, null, null).andExpect(status().isOk())).get("status").asString()).isEqualTo("done");
        // ... and nothing of the doctor, pharmacy, lab, billing, patient, ward desks
        post("/api/v1/hospital-operations/worklist-items/" + itemOf("doctor", j.pid()) + "/complete", tn, null, null).andExpect(status().isForbidden());
        post("/api/v1/hospital-operations/admission-requests", tn, "{\"patientId\":\"" + j.pid() + "\",\"provisionalDiagnosis\":\"x\"}", key("ar")).andExpect(status().isForbidden());
        post("/api/v1/hospital-operations/administrations", tn, "{\"patientId\":\"" + j.pid() + "\",\"kind\":\"service\",\"itemRef\":\"X\",\"quantity\":1}", key("ad")).andExpect(status().isForbidden());
        post("/api/v1/hospital-operations/worklist-items/" + itemOf("admission", j.pid()) + "/bed-assignment", tn, "{\"bedId\":\"x\"}", key("bd")).andExpect(status().isForbidden());
        post("/api/v1/outpatient-clinical/preconsults", tn, "{\"patientId\":\"" + j.pid() + "\",\"reasonForVisit\":\"x\",\"symptoms\":[\"x\"],\"durationValue\":1,\"durationUnit\":\"days\",\"tookPriorMedication\":false,\"painScore\":1,\"vitals\":{\"heartRate\":70}}", key("pc")).andExpect(status().isForbidden());
        for (String url : List.of("/api/v1/revenue-cycle/invoices", "/api/v1/diagnostics/lab-orders", "/api/v1/orders-medication/stock-lots"))
            get(url, tn).andExpect(status().isForbidden());
        // nurse audit (X1, X5): the patient directory and the ward admissions are nursing work now; editing a patient and admitting stay refused
        for (String url : List.of("/api/v1/patient-access/patients", "/api/v1/inpatient-acute/admissions"))
            get(url, tn).andExpect(status().isOk());
        // an unknown patient is 404, not a role leak
        post("/api/v1/hospital-operations/check-ins", tn, "{\"patientId\":\"no-such-patient\"}", key("ci")).andExpect(status().isNotFound());
    }

    @Test
    void theCashierReadsBillsRecordsPaymentsAndPricesUnpricedLines() throws Exception {
        String pid = patient("Desk Cash Patient");
        RequestPostProcessor cash = login(T, "cashier");
        // two unpriced service charges on one open invoice (no tariff configured)
        for (String ref : List.of("DESK-A", "DESK-B"))
            post("/api/v1/hospital-operations/administrations", clinician, "{\"patientId\":\"" + pid + "\",\"kind\":\"service\",\"itemRef\":\"" + ref + "\",\"description\":\"Svc " + ref + "\",\"quantity\":2}", key("svc")).andExpect(status().isCreated());
        drain();
        JsonNode list = json(get("/api/v1/revenue-cycle/invoices?patientId=" + pid, cash).andExpect(status().isOk())).get("items");
        assertThat(list).hasSize(1);
        String inv = list.get(0).get("id").asString();
        assertThat(list.get(0).get("totalAmount").asLong()).isZero();
        assertThat(list.get(0).get("lines")).hasSize(2);
        get("/api/v1/revenue-cycle/invoices/" + inv, cash).andExpect(status().isOk());
        get("/api/v1/revenue-cycle/invoices/" + inv + "/payments", cash).andExpect(status().isOk());
        get("/api/v1/revenue-cycle/payments", cash).andExpect(status().isOk());
        assertThat(items("cashier", pid, cash)).hasSize(1);   // the bill is in the cashier queue

        String price0 = "/api/v1/revenue-cycle/invoices/" + inv + "/lines/0/price", price1 = "/api/v1/revenue-cycle/invoices/" + inv + "/lines/1/price";
        // never a guess: no price / zero / negative / non-integer are refused and the line stays unpriced
        for (String bad : List.of("{}", "{\"unitPrice\":0}", "{\"unitPrice\":-100}", "{\"unitPrice\":null}"))
            post(price0, cash, bad, null).andExpect(status().isBadRequest());
        post(price0, cash, "{\"unitPrice\":12.5}", null).andExpect(status().isBadRequest());
        post("/api/v1/revenue-cycle/invoices/" + inv + "/lines/7/price", cash, "{\"unitPrice\":500}", null).andExpect(status().isNotFound());
        post("/api/v1/revenue-cycle/invoices/" + inv + "/lines/x/price", cash, "{\"unitPrice\":500}", null).andExpect(status().isNotFound());
        assertThat(owned("select count(*) from revenue_cycle.invoice_line where tenant_id = ? and invoice_id = ? and unpriced", T, inv)).isEqualTo(2);
        // price line 0: 2 x 1500, total recalculated in whole XAF
        JsonNode p = json(post(price0, cash, "{\"unitPrice\":1500}", null).andExpect(status().isOk()));
        assertThat(p.get("replay").asBoolean()).isFalse();
        assertThat(p.at("/invoice/lines/0/unitPrice").asLong()).isEqualTo(1500);
        assertThat(p.at("/invoice/lines/0/total").asLong()).isEqualTo(3000);
        assertThat(p.at("/invoice/lines/0/unpriced").asBoolean()).isFalse();
        assertThat(p.at("/invoice/lines/1/unpriced").asBoolean()).isTrue();
        assertThat(p.at("/invoice/subtotal").asLong()).isEqualTo(3000);
        assertThat(p.at("/invoice/totalAmount").asLong()).isEqualTo(3000);
        assertThat(p.at("/invoice/balanceDue").asLong()).isEqualTo(3000);
        // idempotent: the same price again changes nothing; another price for the priced line is a conflict
        JsonNode again = json(post(price0, cash, "{\"unitPrice\":1500}", null).andExpect(status().isOk()));
        assertThat(again.get("replay").asBoolean()).isTrue();
        assertThat(again.at("/invoice/totalAmount").asLong()).isEqualTo(3000);
        post(price0, cash, "{\"unitPrice\":1600}", null).andExpect(status().isConflict());
        assertThat(owned("select count(*) from revenue_cycle.invoice_line_pricing where tenant_id = ? and invoice_id = ?", T, inv)).isEqualTo(1);
        assertThat(owned("select version from revenue_cycle.invoice where tenant_id = ? and id = ?", T, inv)).isEqualTo(owned("select version from revenue_cycle.invoice where tenant_id = ? and id = ?", T, inv));
        // the cashier records a payment (cash); the balance falls
        JsonNode pay = json(post("/api/v1/revenue-cycle/invoices/" + inv + "/payments", cash, "{\"amount\":1000,\"method\":\"cash\"}", key("pay")).andExpect(status().isCreated()));
        assertThat(pay.get("amount").asLong()).isEqualTo(1000);
        assertThat(json(get("/api/v1/revenue-cycle/invoices/" + inv, cash)).get("balanceDue").asLong()).isEqualTo(2000);
        // pricing the other line (partial invoice) raises the balance by 2 x 700; paying all of it closes the invoice
        JsonNode p2 = json(post(price1, cash, "{\"unitPrice\":700}", null).andExpect(status().isOk()));
        assertThat(p2.at("/invoice/totalAmount").asLong()).isEqualTo(4400);
        assertThat(p2.at("/invoice/balanceDue").asLong()).isEqualTo(3400);
        assertThat(p2.at("/invoice/status").asString()).isEqualTo("partial");
        post("/api/v1/revenue-cycle/invoices/" + inv + "/payments", cash, "{\"amount\":3400,\"method\":\"cash\"}", key("pay")).andExpect(status().isCreated());
        // a paid invoice is never changed: a (new) unpriced line cannot be priced on it
        assertThat(json(get("/api/v1/revenue-cycle/invoices/" + inv, cash)).get("status").asString()).isEqualTo("paid");
        OWNER.update("insert into revenue_cycle.invoice_line (tenant_id, invoice_id, position, facility_id, description, quantity, unit_price, total, category, unpriced) select tenant_id, id, 2, facility_id, 'Late unpriced', 1, 0, 0, 'procedure', true from revenue_cycle.invoice where tenant_id = ? and id = ?", T, inv);
        post("/api/v1/revenue-cycle/invoices/" + inv + "/lines/2/price", cash, "{\"unitPrice\":900}", null).andExpect(status().isBadRequest());
        assertThat(owned("select count(*) from revenue_cycle.invoice_line where tenant_id = ? and invoice_id = ? and position = 2 and unpriced", T, inv)).isEqualTo(1);
        assertThat(json(get("/api/v1/revenue-cycle/invoices/" + inv, cash)).get("totalAmount").asLong()).isEqualTo(4400);
        // audited: who priced what, never patient data
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ? and action = 'CREATE_INVOICE' and details like 'Priced line%' and actor_id = ?", T, "u-cashier-" + T)).isEqualTo(2);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ? and details ilike '%Desk Cash Patient%'", T)).isZero();
        assertThat(owned("select count(*) from revenue_cycle.invoice_line_pricing where tenant_id = ? and invoice_id = ? and priced_by_actor = ?", T, inv, "u-cashier-" + T)).isEqualTo(2);
        // the database itself keeps lines fixed: only unpriced -> priced is possible, and the pricing record is insert-only
        assertThatThrownBy(() -> OWNER.update("update revenue_cycle.invoice_line set unit_price = 1, total = quantity where tenant_id = ? and invoice_id = ? and position = 0", T, inv)).hasMessageContaining("unpriced to priced");
        assertThatThrownBy(() -> OWNER.update("update revenue_cycle.invoice_line set unpriced = true, unit_price = 0, total = 0 where tenant_id = ? and invoice_id = ? and position = 0", T, inv)).hasMessageContaining("unpriced to priced");
        assertThatThrownBy(() -> OWNER.update("update revenue_cycle.invoice_line set description = 'changed' where tenant_id = ? and invoice_id = ? and position = 2", T, inv)).hasMessageContaining("unpriced to priced");
        assertThat(owned("select count(*) from (select has_table_privilege('opes_app', 'revenue_cycle.invoice_line_pricing', 'UPDATE') u union all select has_table_privilege('opes_app', 'revenue_cycle.invoice_line_pricing', 'DELETE')) x where u")).isZero();
        assertThat(owned("select count(*) from (select has_table_privilege('opes_app', 'revenue_cycle.invoice_line', 'DELETE') u) x where u")).isZero();
        // tenant isolation of the pricing endpoint: another tenant's admin cannot price this invoice
        OWNER.update("insert into revenue_cycle.invoice_line (tenant_id, invoice_id, position, facility_id, description, quantity, unit_price, total, category, unpriced) select tenant_id, id, 3, facility_id, 'Other unpriced', 1, 0, 0, 'procedure', true from revenue_cycle.invoice where tenant_id = ? and id = ?", T, inv);
        post("/api/v1/revenue-cycle/invoices/" + inv + "/lines/3/price", login(A, "admin"), "{\"unitPrice\":1}", null).andExpect(status().isNotFound());
        // what the cashier may NOT do
        String pid2 = patient("Desk Cash Patient Two");
        // pharmacy audit: the cashier now issues an invoice (also to a walk-in customer) and opens / closes their own shift
        post("/api/v1/revenue-cycle/invoices", cash, "{\"patientId\":\"" + pid2 + "\",\"dueDate\":\"2030-01-31\",\"lines\":[{\"description\":\"x\",\"quantity\":1,\"unitPrice\":1,\"category\":\"consultation\"}]}", key("inv")).andExpect(status().isCreated());
        JsonNode walkIn = json(post("/api/v1/revenue-cycle/invoices", cash, "{\"customerName\":\"Comptoir\",\"facilityId\":\"fac_a\",\"dueDate\":\"2030-01-31\",\"lines\":[{\"description\":\"Paracetamol\",\"quantity\":2,\"unitPrice\":250,\"category\":\"pharmacy\"}]}", key("inv-w")).andExpect(status().isCreated()));
        assertThat(walkIn.get("walkIn").asBoolean()).isTrue();
        assertThat(walkIn.get("patientName").asString()).isEqualTo("Comptoir");
        get("/api/v1/revenue-cycle/cashier-shifts/current", cash).andExpect(status().isNotFound());   // "current" = the caller's own open shift
        String shift = json(post("/api/v1/revenue-cycle/cashier-shifts", cash, "{\"facilityId\":\"fac_a\",\"cashierName\":\"C\",\"deskName\":\"D\",\"openingFloatXaf\":0}", key("sh")).andExpect(status().isCreated())).get("id").asString();
        assertThat(json(get("/api/v1/revenue-cycle/cashier-shifts/current", cash).andExpect(status().isOk())).get("id").asString()).isEqualTo(shift);
        post("/api/v1/revenue-cycle/cashier-shifts/" + shift + "/close", cash, "{\"countedPhysicalCashXaf\":0,\"supervisorSignOff\":\"Sup\"}", null).andExpect(status().isOk());
        get("/api/v1/revenue-cycle/catalogue-items", cash).andExpect(status().isOk());
        get("/api/v1/patient-access/patients", cash).andExpect(status().isOk());
        get("/api/v1/revenue-cycle/gateway-logs", cash).andExpect(status().isForbidden());
        post("/api/v1/revenue-cycle/catalogue-items/import", cash, "{\"items\":[{\"kind\":\"service\",\"code\":\"c\",\"name\":\"n\"}]}", null).andExpect(status().isForbidden());
        post("/api/v1/hospital-operations/worklist-items/" + itemOf("cashier", pid) + "/complete", cash, null, null).andExpect(status().isForbidden());   // the bill closes when it is paid, not by hand
        for (String url : List.of("/api/v1/diagnostics/lab-orders", "/api/v1/orders-medication/stock-lots", "/api/v1/revenue-cycle/journal-entries", "/api/v1/governance/audit-log-entries"))
            get(url, cash).andExpect(status().isForbidden());
        // the admin can price too (the same rule): a second invoice
        String pid3 = patient("Desk Cash Patient Three");
        post("/api/v1/hospital-operations/administrations", clinician, "{\"patientId\":\"" + pid3 + "\",\"kind\":\"service\",\"itemRef\":\"DESK-C\",\"quantity\":1}", key("svc")).andExpect(status().isCreated());
        String inv3 = json(get("/api/v1/revenue-cycle/invoices?patientId=" + pid3, admin)).get("items").get(0).get("id").asString();
        assertThat(json(post("/api/v1/revenue-cycle/invoices/" + inv3 + "/lines/0/price", admin, "{\"unitPrice\":2500}", null).andExpect(status().isOk())).at("/invoice/totalAmount").asLong()).isEqualTo(2500);
        // a clinician and a patient token cannot price
        post("/api/v1/revenue-cycle/invoices/" + inv3 + "/lines/0/price", clinician, "{\"unitPrice\":2600}", null).andExpect(status().isForbidden());
        post("/api/v1/revenue-cycle/invoices/" + inv3 + "/lines/0/price", login(T, "patient"), "{\"unitPrice\":2600}", null).andExpect(status().isForbidden());
    }

    @Test
    void theLabTechnicianEntersResultsAndTheRadiographerReportsStudiesEachOnlyOnTheirOwnSide() throws Exception {
        Journey j = journey("Desk Lab Patient", 100);
        RequestPostProcessor lab = login(T, "lab_technician"), rad = login(T, "radiographer");
        // lab
        assertThat(items("lab", j.pid(), lab)).hasSize(1);
        get("/api/v1/diagnostics/lab-orders", lab).andExpect(status().isOk());
        get("/api/v1/diagnostics/lab-orders/" + j.labId(), lab).andExpect(status().isOk());
        post("/api/v1/diagnostics/lab-orders/" + j.labId() + "/specimen", lab, "{\"specimenStatus\":\"collected\",\"note\":\"ok\"}", null).andExpect(status().isOk());
        JsonNode done = json(post("/api/v1/diagnostics/lab-orders/" + j.labId() + "/results", lab, "{\"results\":[{\"parameter\":\"Hb\",\"value\":\"12\",\"unit\":\"g/dL\",\"referenceRange\":\"12-16\",\"flag\":\"normal\"}],\"interpretation\":\"ok\"}", null).andExpect(status().isOk()));
        assertThat(done.get("status").asString()).isNotEqualTo("pending");
        drain();
        assertThat(items("lab", j.pid(), lab)).isEmpty();   // the result closed the lab item
        post("/api/v1/diagnostics/lab-orders", lab, "{\"patientId\":\"" + j.pid() + "\",\"testCategory\":\"hematology\",\"testName\":\"X\",\"specimenType\":\"blood\",\"urgency\":\"urgent\"}", key("lo")).andExpect(status().isForbidden());
        post("/api/v1/diagnostics/lab-orders/" + j.labId() + "/cancel", lab, "{\"reason\":\"x\"}", null).andExpect(status().isForbidden());
        post("/api/v1/hospital-operations/worklist-items/" + itemOf("imaging", j.pid()) + "/complete", lab, null, null).andExpect(status().isForbidden());
        for (String url : List.of("/api/v1/diagnostics/radiology-studies", "/api/v1/diagnostics/radiology-studies/" + j.radId(), "/api/v1/patient-access/patients", "/api/v1/revenue-cycle/invoices", "/api/v1/orders-medication/stock-lots"))
            get(url, lab).andExpect(status().isForbidden());
        post("/api/v1/diagnostics/radiology-studies/" + j.radId() + "/complete", lab, "{\"findings\":\"x\",\"interpretation\":\"y\"}", null).andExpect(status().isForbidden());
        // imaging
        assertThat(items("imaging", j.pid(), rad)).hasSize(1);
        get("/api/v1/diagnostics/radiology-studies", rad).andExpect(status().isOk());
        get("/api/v1/diagnostics/radiology-studies/" + j.radId(), rad).andExpect(status().isOk());
        post("/api/v1/diagnostics/radiology-studies/" + j.radId() + "/complete", rad, "{\"findings\":\"clear\",\"interpretation\":\"normal\"}", null).andExpect(status().isOk());
        drain();
        assertThat(items("imaging", j.pid(), rad)).isEmpty();
        post("/api/v1/diagnostics/radiology-studies", rad, "{\"patientId\":\"" + j.pid() + "\",\"studyType\":\"ultrasound\",\"bodyPart\":\"abdomen\"}", key("ro")).andExpect(status().isForbidden());
        for (String url : List.of("/api/v1/diagnostics/lab-orders", "/api/v1/diagnostics/lab-orders/" + j.labId(), "/api/v1/patient-access/patients", "/api/v1/revenue-cycle/invoices"))
            get(url, rad).andExpect(status().isForbidden());
        post("/api/v1/diagnostics/lab-orders/" + j.labId() + "/results", rad, "{\"results\":[{\"parameter\":\"Hb\",\"value\":\"9\",\"unit\":\"g/dL\",\"referenceRange\":\"12-16\",\"flag\":\"low\"}],\"interpretation\":\"x\"}", null).andExpect(status().isForbidden());
        get("/api/v1/hospital-operations/queues/lab?status=done&patientId=" + j.pid(), rad).andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------------------------------------------------------------------------------
    @Test
    void bedCheckInAdmitsThroughInpatientAcuteAndClosesTheAdmissionRequest() throws Exception {
        Journey j = journey("Desk Bed Patient", 100);
        String ward = json(post("/api/v1/inpatient-acute/wards", admin, "{\"facilityId\":\"fac_a\",\"name\":\"Desk Ward\",\"category\":\"general\",\"capacity\":4}", null).andExpect(status().isCreated())).get("id").asString();
        String bed1 = json(post("/api/v1/inpatient-acute/wards/" + ward + "/beds", admin, "{\"label\":\"D-01\"}", null).andExpect(status().isCreated())).get("id").asString();
        String bed2 = json(post("/api/v1/inpatient-acute/wards/" + ward + "/beds", admin, "{\"label\":\"D-02\"}", null).andExpect(status().isCreated())).get("id").asString();
        String req = itemOf("admission", j.pid());
        String url = "/api/v1/hospital-operations/worklist-items/" + req + "/bed-assignment";
        // role first: a desk role, a patient, a partner are refused before anything is looked at
        for (String r : List.of("triage_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "patient", "fhir_partner", "research_officer"))
            post(url, login(T, r), "{\"bedId\":\"" + bed1 + "\"}", key("bd")).andExpect(status().isForbidden());
        assertThat(owned("select count(*) from inpatient_acute.admission where tenant_id = ? and patient_id = ?", T, j.pid())).isZero();
        post(url, clinician, "{\"bedId\":\"" + bed1 + "\"}", null).andExpect(status().isBadRequest());                        // key required
        post(url, clinician, "{}", key("bd")).andExpect(status().isBadRequest());                                                 // bed required
        post(url, clinician, "{\"bedId\":\"no-such-bed\"}", key("bd")).andExpect(status().isNotFound());
        post(url, clinician, "{\"bedId\":\"" + bed1 + "\",\"wardId\":\"another-ward\"}", key("bd")).andExpect(status().isBadRequest());   // the bed is not in that ward
        post("/api/v1/hospital-operations/worklist-items/" + itemOf("lab", j.pid()) + "/bed-assignment", clinician, "{\"bedId\":\"" + bed1 + "\"}", key("bd")).andExpect(status().isBadRequest());   // only admission requests
        assertThat(owned("select count(*) from inpatient_acute.admission where tenant_id = ? and patient_id = ?", T, j.pid())).isZero();
        String k = key("bd");
        JsonNode a = json(post(url, clinician, "{\"bedId\":\"" + bed1 + "\",\"wardId\":\"" + ward + "\"}", k).andExpect(status().isCreated()));
        assertThat(a.get("replay").asBoolean()).isFalse();
        assertThat(a.at("/item/status").asString()).isEqualTo("done");
        assertThat(a.get("bedId").asString()).isEqualTo(bed1);
        assertThat(owned("select count(*) from inpatient_acute.admission where tenant_id = ? and patient_id = ? and bed_id = ? and status = 'admitted'", T, j.pid(), bed1)).isEqualTo(1);
        assertThat(owned("select count(*) from inpatient_acute.bed where tenant_id = ? and id = ? and status = 'occupied'", T, bed1)).isEqualTo(1);
        assertThat(json(get("/api/v1/inpatient-acute/admissions/" + a.get("admissionId").asString(), clinician)).get("provisionalDiagnosis").asString()).isEqualTo("Severe malaria");   // from the doctor's order
        // the same key replays: no second admission; the same item with a new key is refused (done), another bed too
        JsonNode r = json(post(url, clinician, "{\"bedId\":\"" + bed1 + "\",\"wardId\":\"" + ward + "\"}", k).andExpect(status().isCreated()));
        assertThat(r.get("replay").asBoolean()).isTrue();
        assertThat(r.get("admissionId").asString()).isEqualTo(a.get("admissionId").asString());
        post(url, clinician, "{\"bedId\":\"" + bed1 + "\",\"wardId\":\"" + ward + "\"}", key("bd")).andExpect(status().isBadRequest());
        post(url, clinician, "{\"bedId\":\"" + bed2 + "\"}", k).andExpect(status().isConflict());     // same key, different request
        assertThat(owned("select count(*) from inpatient_acute.admission where tenant_id = ? and patient_id = ?", T, j.pid())).isEqualTo(1);
        assertThat(owned("select count(*) from inpatient_acute.bed where tenant_id = ? and id = ? and status = 'occupied'", T, bed2)).isZero();
        assertThat(items("admission", j.pid(), clinician)).isEmpty();
        // another tenant never sees or uses it
        post(url, login(A, "admin"), "{\"bedId\":\"" + bed2 + "\"}", key("bd")).andExpect(status().isNotFound());
        // flag OFF -> 404
        OWNER.update("update platform.tenant_feature_flags set enabled = false where tenant_id = ? and flag = 'api.hospital_operations'", T);
        try { post(url, clinician, "{\"bedId\":\"" + bed2 + "\"}", key("bd")).andExpect(status().isNotFound()); }
        finally { OWNER.update("update platform.tenant_feature_flags set enabled = true where tenant_id = ? and flag = 'api.hospital_operations'", T); }
    }

    @Test
    void theCatalogueImportDryRunCountsWhatWouldHappenAndWritesNothing() throws Exception {
        post("/api/v1/revenue-cycle/catalogue-items", admin, "{\"kind\":\"service\",\"code\":\"DRY-EXIST\",\"name\":\"Existing\"}", key("c")).andExpect(status().isCreated());
        String rows = "{\"kind\":\"service\",\"code\":\"DRY-NEW1\",\"name\":\"New one\"},{\"kind\":\"service\",\"code\":\"DRY-NEW2\",\"name\":\"New two\",\"tariffCode\":\"T1\"},"
                + "{\"kind\":\"service\",\"code\":\"DRY-EXIST\",\"name\":\"Existing renamed\"},{\"kind\":\"service\",\"code\":\"DRY-NEW1\",\"name\":\"New one\"},"
                + "{\"kind\":\"nonsense\",\"code\":\"DRY-BAD1\",\"name\":\"Bad kind\"},{\"kind\":\"service\",\"code\":\"\",\"name\":\"No code\"}";
        int items = owned("select count(*) from revenue_cycle.catalogue_item where tenant_id = ?", T);
        int audit = owned("select count(*) from governance.audit_entry where tenant_id = ?", T);
        JsonNode dry = json(post("/api/v1/revenue-cycle/catalogue-items/import", admin, "{\"dryRun\":true,\"items\":[" + rows + "]}", null).andExpect(status().isOk()));
        assertThat(dry.get("dryRun").asBoolean()).isTrue();
        assertThat(dry.get("created").asInt()).isEqualTo(2);
        assertThat(dry.get("updated").asInt()).isEqualTo(1);
        assertThat(dry.get("unchanged").asInt()).isEqualTo(1);   // the repeated DRY-NEW1 sees the file's own first row
        assertThat(dry.get("rejected").asInt()).isEqualTo(2);
        assertThat(dry.get("rejects").get(0).get("row").asInt()).isEqualTo(5);
        assertThat(dry.get("rejects").get(0).get("reason").asString()).containsIgnoringCase("kind");
        assertThat(dry.get("rejects").get(1).get("row").asInt()).isEqualTo(6);
        // nothing was written: not a catalogue row, not an audit entry
        assertThat(owned("select count(*) from revenue_cycle.catalogue_item where tenant_id = ?", T)).isEqualTo(items);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ?", T)).isEqualTo(audit);
        assertThat(owned("select count(*) from revenue_cycle.catalogue_item where tenant_id = ? and code in ('DRY-NEW1','DRY-NEW2')", T)).isZero();
        // a real import of the same file is all or nothing and refuses on the first bad row; the dry-run counts of the VALID rows are exactly what the real import then does
        post("/api/v1/revenue-cycle/catalogue-items/import", admin, "{\"items\":[" + rows + "]}", null).andExpect(status().isBadRequest());
        assertThat(owned("select count(*) from revenue_cycle.catalogue_item where tenant_id = ?", T)).isEqualTo(items);
        String good = rows.substring(0, rows.indexOf(",{\"kind\":\"nonsense\""));
        JsonNode dry2 = json(post("/api/v1/revenue-cycle/catalogue-items/import", admin, "{\"dryRun\":true,\"items\":[" + good + "]}", null).andExpect(status().isOk()));
        assertThat(dry2.get("rejected").asInt()).isZero();
        JsonNode real = json(post("/api/v1/revenue-cycle/catalogue-items/import", admin, "{\"items\":[" + good + "]}", null).andExpect(status().isOk()));
        assertThat(real.get("dryRun").asBoolean()).isFalse();
        assertThat(real.get("created").asInt()).isEqualTo(dry2.get("created").asInt());
        assertThat(real.get("updated").asInt()).isEqualTo(dry2.get("updated").asInt());
        assertThat(real.get("unchanged").asInt()).isEqualTo(dry2.get("unchanged").asInt());
        assertThat(real.get("rejected").asInt()).isZero();
        assertThat(owned("select count(*) from revenue_cycle.catalogue_item where tenant_id = ?", T)).isEqualTo(items + 2);
        // a dry run is a write endpoint for the role check too: roles that may not import cannot probe the catalogue with it
        for (String r : List.of("clinician", "cashier", "pharmacist", "patient"))
            post("/api/v1/revenue-cycle/catalogue-items/import", login(T, r), "{\"dryRun\":true,\"items\":[" + good + "]}", null).andExpect(status().isForbidden());
        post("/api/v1/revenue-cycle/catalogue-items/import", admin, "{\"dryRun\":true}", null).andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------------------------------------------------------------------------------
    @Test
    void aTenantAdminGrantsTheDeskRolesThroughMembershipsAndNeverThePlatformPartnerResearchOrPatientRoles() throws Exception {
        String sub = "desk-user-" + System.nanoTime();
        post("/api/v1/platform/user-memberships", admin, "{\"subjectId\":\"" + sub + "\",\"displayName\":\"Synthetic Desk User\",\"facilityIds\":[\"*\"],\"reason\":\"onboarding\"}", null).andExpect(status().isCreated());
        String url = "/api/v1/platform/user-memberships/" + sub + "/login-roles";
        long v = json(get(url, admin).andExpect(status().isOk())).get("version").asLong();
        // refused: platform, partner, research, patient roles and unknown names (nothing changes)
        for (String r : List.of("saas_admin", "platform_admin", "fhir_partner", "research_officer", "patient"))
            send("PUT", url, admin, "{\"roles\":[\"" + r + "\"],\"version\":" + v + ",\"reason\":\"escalate\"}", null).andExpect(status().isForbidden());
        send("PUT", url, admin, "{\"roles\":[\"root\"],\"version\":" + v + ",\"reason\":\"x\"}", null).andExpect(status().isBadRequest());
        assertThat(json(get(url, admin)).get("roles")).isEmpty();
        // allowed: every desk role, together
        JsonNode ok = json(send("PUT", url, admin, "{\"roles\":[\"triage_nurse\",\"pharmacist\",\"cashier\",\"lab_technician\",\"radiographer\"],\"version\":" + v + ",\"reason\":\"desk staff\"}", null).andExpect(status().isOk()));
        assertThat(ok.get("roles")).extracting(JsonNode::asString).containsExactlyInAnyOrder("cashier", "lab_technician", "pharmacist", "radiographer", "triage_nurse");
        // only an admin may do it: a cashier, a clinician and a desk role cannot
        for (String r : List.of("cashier", "clinician", "pharmacist", "patient"))
            send("PUT", url, login(T, r), "{\"roles\":[\"cashier\"],\"version\":" + (v + 1) + ",\"reason\":\"x\"}", null).andExpect(status().isForbidden());
        // the catalogue path: a zero-permission catalogue role (cashier) now appears as the cashier login role in the user's claims; pharmacist stays refused for a plain admin (dispense_pharmacy is not his)
        String sub2 = "desk-user2-" + System.nanoTime();
        post("/api/v1/platform/user-memberships", admin, "{\"subjectId\":\"" + sub2 + "\",\"displayName\":\"Synthetic Desk User 2\",\"facilityIds\":[\"*\"],\"reason\":\"onboarding\"}", null).andExpect(status().isCreated());
        post("/api/v1/platform/roles/assignments/grant", admin, "{\"subjectId\":\"" + sub2 + "\",\"roleKey\":\"cashier\",\"reason\":\"desk\"}", null).andExpect(status().is2xxSuccessful());
        assertThat(json(get("/api/v1/platform/user-memberships/" + sub2 + "/claims", admin).andExpect(status().isOk())).get("roles")).extracting(JsonNode::asString).contains("cashier");
        post("/api/v1/platform/roles/assignments/grant", admin, "{\"subjectId\":\"" + sub2 + "\",\"roleKey\":\"pharmacist\",\"reason\":\"desk\"}", null).andExpect(status().isForbidden());
    }

    @Test
    void aDeskTokenCarriesNoMoreThanItsOwnRoleAndAnUnknownRoleIsStillDropped() throws Exception {
        // the identity of a desk token says who it is and nothing else; unknown roles are dropped by the converter (a token with only unknown roles has no role and is refused everywhere)
        get("/api/v1/platform/identity/me", login(T, "pharmacist")).andExpect(status().isOk());
        for (String url : List.of("/api/v1/platform/user-memberships", "/api/v1/platform/roles", "/api/v1/platform/api-clients", "/api/v1/platform/webhooks/subscriptions"))
            for (String r : OWN_QUEUE.keySet()) get(url, login(T, r)).andExpect(status().isForbidden());
        get("/api/v1/hospital-operations/queues/pharmacy", login(T, "pharmacist_extra")).andExpect(status().isForbidden());
    }
}
