package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/**
 * feat/rbac-tightening (owner-approved access changes), over real HTTP with the real chain and PostgreSQL as the NOBYPASSRLS application role:
 * (1) pharmacy_assistant dispenses against an existing verified order, views stock and takes payment for a pharmacy sale, and is refused verification,
 * dispense review, prices, stock adjustments and clinical notes; (2) an admin reads clinical content only through an active break-glass session for THAT
 * patient (audited BREAK_GLASS_ACCESS, outbox alert, sensitive-read log), while registration and billing stay routine; (3) cashier has no clinical messaging;
 * (4) clinician no longer reads invoices/payments; (5) ward_nurse has the ward work of triage_nurse but not the triage queue.
 */
class RbacTighteningE2eTest extends RxE2eBase {
    private final RequestPostProcessor admin = login(A, "admin");
    private final RequestPostProcessor clinician = login(A, "clinician");
    private final RequestPostProcessor pharmacist = login(A, "pharmacist");
    private final RequestPostProcessor assistant = login(A, "pharmacy_assistant");
    private final RequestPostProcessor ward = login(A, "ward_nurse");
    private final RequestPostProcessor triage = login(A, "triage_nurse");
    private final RequestPostProcessor cashier = login(A, "cashier");

    @BeforeAll
    static void gates() { enableClinicalGates(A); enableW3Gates(A); }

    /** Tenant A is shared by every e2e class: switch the W3 record gates back OFF (their default) so classes that run after this one (reverse order in CI) are not gated. */
    @org.junit.jupiter.api.AfterAll
    static void gatesOff() { OWNER.update("update platform.w3_gate set enabled = false where tenant_id = ?", A); }

    private String patient(String name, String phone, String key) throws Exception {
        return json(post("/api/v1/patient-access/patients", admin, "{\"facilityId\":\"fac_a\",\"fullName\":\"" + name + "\",\"age\":40,\"gender\":\"female\",\"phone\":\"" + phone + "\",\"village\":\"V\"}", key)
                .andExpect(status().isCreated())).get("id").asString();
    }

    private String encounter(String pid, String key) throws Exception {
        String visit = json(post("/api/v1/outpatient-clinical/preconsults", clinician, "{\"patientId\":\"" + pid + "\",\"reasonForVisit\":\"Fever\",\"symptoms\":[\"fever\"],\"durationValue\":2,"
                + "\"durationUnit\":\"days\",\"tookPriorMedication\":false,\"painScore\":3,\"vitals\":{\"heartRate\":72,\"temperatureC\":38.5}}", key + "-tri").andExpect(status().isCreated())).at("/preconsult/id").asString();
        return json(post("/api/v1/outpatient-clinical/encounters", clinician, "{\"patientId\":\"" + pid + "\",\"preconsultId\":\"" + visit + "\",\"clinicianName\":\"Dr. Synthetic\",\"clinicianRole\":\"doctor\","
                + "\"chiefComplaint\":\"Fever\",\"examinationNotes\":\"ok\",\"primaryDiagnosis\":\"Synthetic dx\",\"followUpRequired\":false,\"vitals\":{\"temperatureC\":38.2}}", key)
                .andExpect(status().isCreated())).at("/encounter/id").asString();
    }

    // ---- 1. pharmacy_assistant ---------------------------------------------------------------------------------------------------------
    @Test
    void pharmacyAssistantDispensesAndSellsButNeverVerifiesPricesOrAdjusts() throws Exception {
        String pid = patient("Synthetic Counter", "+237600077001", "rbac-pa-pt");
        String lot = json(post("/api/v1/orders-medication/stock-lots", clinician, "{\"facilityId\":\"fac_a\",\"name\":\"Synthetic PA drug\",\"genericName\":\"g\",\"category\":\"antimalarial\",\"form\":\"tablet\","
                + "\"unit\":\"strips\",\"quantity\":40,\"minThreshold\":5,\"batchNumber\":\"B-PA\",\"expiryDate\":\"2031-01-01\"}", "rbac-pa-lot").andExpect(status().isCreated())).get("id").asString();
        String enc = encounter(pid, "rbac-pa-enc");
        JsonNode ord = json(post("/api/v1/orders-medication/prescription-orders", clinician, "{\"encounterId\":\"" + enc + "\",\"prescriberLicenceNumber\":\"LIC-PA\",\"signatureRef\":\"SIG-PA\","
                + "\"lines\":[{\"medicationId\":\"" + lot + "\",\"medicationName\":\"Synthetic PA drug\",\"dosage\":\"1\",\"frequency\":\"OD\",\"durationDays\":3,\"quantity\":6,\"instructions\":\"x\"}]}", "rbac-pa-rx")
                .andExpect(status().isCreated()));
        String rx = ord.get("id").asString();
        // CANNOT verify or open the verification review
        sendIfMatch("POST", "/api/v1/orders-medication/prescription-orders/" + rx + "/verification", assistant, null, null, ord.get("version").asLong()).andExpect(status().isForbidden());
        get("/api/v1/orders-medication/prescription-orders/" + rx + "/dispense-review", assistant).andExpect(status().isForbidden());
        JsonNode ver = json(sendIfMatch("POST", "/api/v1/orders-medication/prescription-orders/" + rx + "/verification", pharmacist, null, null, ord.get("version").asLong()).andExpect(status().isOk()));
        // CAN read the order and dispense against it
        get("/api/v1/orders-medication/prescription-orders/" + rx, assistant).andExpect(status().isOk());
        JsonNode d = json(sendIfMatch("POST", "/api/v1/orders-medication/prescription-orders/" + rx + "/dispensings", assistant, "{\"items\":[{\"lineNo\":0,\"quantity\":6}]}", "rbac-pa-d1", ver.get("version").asLong())
                .andExpect(status().isOk()));
        assertThat(d.at("/order/state").asString()).isEqualTo("dispensed");
        // CAN view stock and lots; CANNOT adjust, count, receive or write off
        assertThat(json(get("/api/v1/orders-medication/stock-lots/" + lot, assistant).andExpect(status().isOk())).get("stockQuantity").asInt()).isEqualTo(34);
        get("/api/v1/orders-medication/stock-lots", assistant).andExpect(status().isOk());
        get("/api/v1/orders-medication/stock-lots/" + lot + "/movements", assistant).andExpect(status().isOk());
        post("/api/v1/orders-medication/stock-lots", assistant, "{\"facilityId\":\"fac_a\",\"name\":\"Synthetic PA drug\",\"genericName\":\"g\",\"category\":\"antimalarial\",\"form\":\"tablet\",\"unit\":\"strips\",\"quantity\":5,\"minThreshold\":1,\"batchNumber\":\"B-PA2\",\"expiryDate\":\"2031-01-01\"}", "rbac-pa-recv").andExpect(status().isForbidden());
        post("/api/v1/orders-medication/stock-lots/" + lot + "/decrements", assistant, "{\"quantity\":1}", "rbac-pa-dec").andExpect(status().isForbidden());
        post("/api/v1/orders-medication/stock-lots/" + lot + "/status-transitions", assistant, "{\"status\":\"recalled\"}", "rbac-pa-st").andExpect(status().isForbidden());
        post("/api/v1/orders-medication/stock-counts", assistant, "{}", "rbac-pa-cnt").andExpect(status().isForbidden());
        post("/api/v1/orders-medication/stock-dispenses", assistant, "{}", "rbac-pa-sd").andExpect(status().isForbidden());   // a dispense WITHOUT a prescription
        // CANNOT change prices or the price catalogue
        get("/api/v1/revenue-cycle/tariff-prices", assistant).andExpect(status().isForbidden());   // the price catalogue is not the desk's (writes are admin only)
        // CAN take payment for a pharmacy sale, never for another invoice
        String sale = json(post("/api/v1/revenue-cycle/invoices", admin, "{\"patientId\":\"" + pid + "\",\"dueDate\":\"2030-01-31\",\"lines\":[{\"description\":\"Synthetic drug\",\"quantity\":1,\"unitPrice\":1500,\"category\":\"pharmacy\"}],"
                + "\"tax\":0,\"discount\":0}", "rbac-pa-inv1").andExpect(status().isCreated())).get("id").asString();
        String consult = json(post("/api/v1/revenue-cycle/invoices", admin, "{\"patientId\":\"" + pid + "\",\"dueDate\":\"2030-01-31\",\"lines\":[{\"description\":\"Consult\",\"quantity\":1,\"unitPrice\":5000,\"category\":\"consultation\"}],"
                + "\"tax\":0,\"discount\":0}", "rbac-pa-inv2").andExpect(status().isCreated())).get("id").asString();
        post("/api/v1/revenue-cycle/invoices/" + sale + "/lines/0/price", assistant, "{\"unitPrice\":1}", null).andExpect(status().isForbidden());
        get("/api/v1/revenue-cycle/invoices/" + sale, assistant).andExpect(status().isOk());
        post("/api/v1/revenue-cycle/invoices/" + sale + "/payments", assistant, "{\"amount\":1500,\"method\":\"cash\"}", "rbac-pa-pay1").andExpect(status().isCreated());
        get("/api/v1/revenue-cycle/invoices/" + sale + "/payments", assistant).andExpect(status().isOk());
        get("/api/v1/revenue-cycle/invoices/" + consult, assistant).andExpect(status().isForbidden());
        post("/api/v1/revenue-cycle/invoices/" + consult + "/payments", assistant, "{\"amount\":100,\"method\":\"cash\"}", "rbac-pa-pay2").andExpect(status().isForbidden());
        JsonNode list = json(get("/api/v1/revenue-cycle/invoices?patientId=" + pid, assistant).andExpect(status().isOk()));
        list.get("items").forEach(i -> assertThat(i.get("id").asString()).isNotEqualTo(consult));
        get("/api/v1/revenue-cycle/invoices", assistant).andExpect(status().isBadRequest());   // the desk sees one patient's pharmacy sales, never the invoice list
        get("/api/v1/revenue-cycle/payments", assistant).andExpect(status().isForbidden());
        // CAN read the pharmacy queue; CANNOT open clinical notes
        get("/api/v1/hospital-operations/queues/pharmacy", assistant).andExpect(status().isOk());
        get("/api/v1/hospital-operations/queues/triage", assistant).andExpect(status().isForbidden());
        get("/api/v1/outpatient-clinical/encounters/" + enc, assistant).andExpect(status().isForbidden());
        get("/api/v1/outpatient-clinical/patients/" + pid + "/progress-notes", assistant).andExpect(status().isForbidden());
    }

    // ---- 2. admin + break-glass -----------------------------------------------------------------------------------------------------
    @Test
    void adminReadsClinicalContentOnlyThroughBreakGlassForThatPatient() throws Exception {
        String pid = patient("Synthetic Glass", "+237600077002", "rbac-bg-pt");
        String other = patient("Synthetic Other", "+237600077003", "rbac-bg-pt2");
        String enc = encounter(pid, "rbac-bg-enc");
        String encOther = encounter(other, "rbac-bg-enc2");
        RequestPostProcessor bgAdmin = login(A, "admin", "u-bg-admin");
        // routine admin work is unchanged: registration (demographics), billing, settings
        get("/api/v1/patient-access/patients/" + pid, bgAdmin).andExpect(status().isOk());
        get("/api/v1/revenue-cycle/invoices", bgAdmin).andExpect(status().isOk());
        get("/api/v1/orders-medication/emar/config", bgAdmin).andExpect(status().isOk());
        // no session: clinical content is refused (with the break-glass hint)
        String refused = get("/api/v1/outpatient-clinical/encounters/" + enc, bgAdmin).andExpect(status().isForbidden()).andReturn().getResponse().getContentAsString();
        assertThat(refused).contains("BREAK_GLASS_REQUIRED");
        get("/api/v1/outpatient-clinical/encounters?patientId=" + pid, bgAdmin).andExpect(status().isForbidden());
        // only an admin may open a session; the justification and the purpose are checked
        post("/api/v1/platform/break-glass-sessions", clinician, "{\"patientId\":\"" + pid + "\",\"purposeCode\":\"emergency_care\",\"purposeText\":\"Patient collapsed in reception\"}", "rbac-bg-c").andExpect(status().isForbidden());
        post("/api/v1/platform/break-glass-sessions", bgAdmin, "{\"patientId\":\"" + pid + "\",\"purposeCode\":\"emergency_care\",\"purposeText\":\"too short\"}", "rbac-bg-s").andExpect(status().isBadRequest());
        post("/api/v1/platform/break-glass-sessions", bgAdmin, "{\"patientId\":\"" + pid + "\",\"purposeCode\":\"not_a_code\",\"purposeText\":\"Patient collapsed in reception\"}", "rbac-bg-p").andExpect(status().isBadRequest());
        post("/api/v1/platform/break-glass-sessions", bgAdmin, "{\"patientId\":\"" + pid + "\",\"purposeCode\":\"emergency_care\",\"purposeText\":\"Patient collapsed in reception\"}", null).andExpect(status().isBadRequest());
        JsonNode s = json(post("/api/v1/platform/break-glass-sessions", bgAdmin, "{\"patientId\":\"" + pid + "\",\"purposeCode\":\"emergency_care\",\"purposeText\":\"Patient collapsed in reception\"}", "rbac-bg-ok")
                .andExpect(status().isCreated()));
        assertThat(s.get("active").asBoolean()).isTrue();
        assertThat(s.get("verification").asString()).contains("verification required");
        assertThat(java.time.Duration.between(java.time.Instant.parse(s.get("startedAt").asString()), java.time.Instant.parse(s.get("expiresAt").asString())).toMinutes()).isEqualTo(60);
        // replay: same session, nothing new
        assertThat(json(post("/api/v1/platform/break-glass-sessions", bgAdmin, "{\"patientId\":\"" + pid + "\",\"purposeCode\":\"emergency_care\",\"purposeText\":\"Patient collapsed in reception\"}", "rbac-bg-ok"))
                .get("id").asString()).isEqualTo(s.get("id").asString());
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = 'ten_a' and action = 'BREAK_GLASS_ACCESS' and entity_id = ?", s.get("id").asString())).isEqualTo(1);
        assertThat(owned("select count(*) from platform.outbox_events where tenant_id = 'ten_a' and event_type = 'platform.break_glass.started' and aggregate_id = ?", s.get("id").asString())).isEqualTo(1);
        // with the session: THIS patient's record opens (and every read is logged), another patient's does not
        get("/api/v1/outpatient-clinical/encounters/" + enc, bgAdmin).andExpect(status().isOk());
        get("/api/v1/outpatient-clinical/encounters?patientId=" + pid, bgAdmin).andExpect(status().isOk());
        get("/api/v1/outpatient-clinical/patients/" + pid + "/vitals-history", bgAdmin).andExpect(status().isOk());
        get("/api/v1/outpatient-clinical/encounters/" + encOther, bgAdmin).andExpect(status().isForbidden());
        get("/api/v1/outpatient-clinical/preconsults", bgAdmin).andExpect(status().isForbidden());   // a cross-patient list is never opened by break-glass
        assertThat(owned("select count(*) from platform.sensitive_read_log where tenant_id = 'ten_a' and category = 'break_glass' and actor_id = 'u-bg-admin' and patient_id = ?", pid)).isEqualTo(3);
        assertThat(owned("select count(*) from platform.sensitive_read_log where tenant_id = 'ten_a' and category = 'break_glass' and patient_id = ?", other)).isZero();
        // a session never opens a clinical write
        post("/api/v1/orders-medication/emar/orders", bgAdmin, "{\"patientId\":\"" + pid + "\"}", "rbac-bg-w").andExpect(status().isForbidden());
        // another admin has no session of their own
        get("/api/v1/outpatient-clinical/encounters/" + enc, login(A, "admin", "u-bg-admin-2")).andExpect(status().isForbidden());
        // an expired session opens nothing
        OWNER.update("update platform.break_glass_session set started_at = now() - interval '2 hours', expires_at = now() - interval '1 hour' where tenant_id = 'ten_a' and id = ?", s.get("id").asString());
        get("/api/v1/outpatient-clinical/encounters/" + enc, bgAdmin).andExpect(status().isForbidden());
        // oversight list and configurable settings
        assertThat(json(get("/api/v1/platform/break-glass-sessions", admin).andExpect(status().isOk())).get("items").size()).isGreaterThanOrEqualTo(1);
        get("/api/v1/platform/break-glass-sessions", clinician).andExpect(status().isForbidden());
        JsonNode cfg = json(get("/api/v1/platform/break-glass-settings", admin).andExpect(status().isOk()));
        assertThat(cfg.get("sessionMinutes").asInt()).isEqualTo(60);
        assertThat(cfg.get("defaults").asBoolean()).isTrue();
        JsonNode saved = json(sendMatch("PUT", "/api/v1/platform/break-glass-settings", admin, "{\"sessionMinutes\":30,\"purposes\":[{\"code\":\"emergency_care\",\"labelEn\":\"Emergency\",\"labelFr\":\"Urgence\",\"enabled\":true,\"sortOrder\":1}]}",
                "rbac-bg-set", cfg.get("version").asLong()).andExpect(status().isOk()));
        assertThat(saved.get("sessionMinutes").asInt()).isEqualTo(30);
        assertThat(saved.get("defaults").asBoolean()).isFalse();
        sendMatch("PUT", "/api/v1/platform/break-glass-settings", admin, "{\"sessionMinutes\":20}", "rbac-bg-set2", 0).andExpect(status().isPreconditionFailed());
        JsonNode s2 = json(post("/api/v1/platform/break-glass-sessions", bgAdmin, "{\"patientId\":\"" + other + "\",\"purposeCode\":\"emergency_care\",\"purposeText\":\"Second synthetic emergency\"}", "rbac-bg-ok2")
                .andExpect(status().isCreated()));
        assertThat(java.time.Duration.between(java.time.Instant.parse(s2.get("startedAt").asString()), java.time.Instant.parse(s2.get("expiresAt").asString())).toMinutes()).isEqualTo(30);
        get("/api/v1/outpatient-clinical/encounters/" + encOther, bgAdmin).andExpect(status().isOk());
    }

    // ---- 3-5 ---------------------------------------------------------------------------------------------------------------------------
    @Test
    void cashierHasNoClinicalMessagingAndClinicianNoInvoices() throws Exception {
        get("/api/v1/patient-engagement/clinical-messaging/conversations", cashier).andExpect(status().isForbidden());
        get("/api/v1/patient-engagement/clinical-messaging/directory", cashier).andExpect(status().isForbidden());
        get("/api/v1/patient-engagement/clinical-messaging/conversations", clinician).andExpect(status().isOk());
        get("/api/v1/patient-engagement/clinical-messaging/conversations", admin).andExpect(status().isForbidden());
        get("/api/v1/patient-engagement/clinical-messaging/settings", admin).andExpect(status().isOk());
        get("/api/v1/revenue-cycle/invoices", clinician).andExpect(status().isForbidden());
        get("/api/v1/revenue-cycle/payments", clinician).andExpect(status().isForbidden());
        get("/api/v1/revenue-cycle/refunds", clinician).andExpect(status().isForbidden());
        get("/api/v1/revenue-cycle/invoices", cashier).andExpect(status().isOk());
        get("/api/v1/revenue-cycle/tariff-prices", clinician).andExpect(status().isOk());   // prices stay readable for the consultation
    }

    @Test
    void wardNurseDoesWardWorkButNotTheTriageQueue() throws Exception {
        for (String url : new String[] {"/api/v1/orders-medication/emar/administrations", "/api/v1/orders-medication/emar/orders", "/api/v1/outpatient-clinical/handovers",
                "/api/v1/outpatient-clinical/practitioner-dashboard"}) {
            get(url, ward).andExpect(status().isOk());
            get(url, triage).andExpect(status().isOk());
        }
        for (String url : new String[] {"/api/v1/outpatient-clinical/patient-queue/tickets", "/api/v1/hospital-operations/queues/triage", "/api/v1/outpatient-clinical/scheduling/appointments"}) {
            get(url, ward).andExpect(status().isForbidden());
            get(url, triage).andExpect(status().isOk());
        }
        post("/api/v1/outpatient-clinical/nursing/preconsults", ward, "{}", "rbac-wn-pre").andExpect(status().isForbidden());
        post("/api/v1/hospital-operations/check-ins", ward, "{}", "rbac-wn-ci").andExpect(status().isForbidden());
        JsonNode dash = json(get("/api/v1/outpatient-clinical/practitioner-dashboard", ward));
        java.util.List<String> keys = new java.util.ArrayList<>();
        dash.get("tiles").forEach(t -> keys.add(t.get("key").asString()));
        assertThat(keys).contains("emar_doses_due", "emar_doses_overdue", "early_warning_alerts").doesNotContain("queue_waiting", "worklist_triage_open");
    }
}
