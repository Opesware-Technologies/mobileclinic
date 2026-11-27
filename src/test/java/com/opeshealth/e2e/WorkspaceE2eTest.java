package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;

/**
 * Services-based workspaces (feat/workspaces): GET /platform/workspace per facility type x role, ETag / 304, admin GET/PUT of services (If-Match,
 * Idempotency-Key, audit, outbox), tenant isolation, and "hide, never block": a hidden service's endpoints still answer per RBAC.
 */
class WorkspaceE2eTest extends E2eBase {
    @BeforeAll
    static void facilities() {
        OWNER.update("insert into platform.facilities (tenant_id, facility_id, display_name) values ('ten_a','ws_legacy','Legacy (never configured)') on conflict do nothing");
        OWNER.update("insert into platform.facilities (tenant_id, facility_id, display_name, facility_type, services) values "
                + "('ten_a','ws_pharm','Pharmacy','pharmacy','{pharmacy_dispensing}'),"
                + "('ten_a','ws_lab','Lab','laboratory','{laboratory}'),"
                + "('ten_a','ws_diag','Diagnostic','diagnostic_centre','{laboratory,imaging}'),"
                + "('ten_a','ws_clinic','Clinic','clinic','{consultation,triage,laboratory,care_plans,telehealth}'),"
                + "('ten_a','ws_put','Put target','hospital','{consultation,triage,emergency,pharmacy_dispensing,laboratory,imaging,inpatient,theatre,maternity,immunisation,care_plans,telehealth,community_outreach}') "
                + "on conflict do nothing");
    }

    JsonNode ws(String facility, String role) throws Exception {
        return json(get("/api/v1/platform/workspace?facilityId=" + facility, login(A, role)).andExpect(status().isOk()));
    }

    static List<String> list(JsonNode n) { List<String> l = new ArrayList<>(); n.forEach(x -> l.add(x.isObject() ? x.get("id").asString() : x.asString())); return l; }

    @Test
    void neverConfiguredFacilityShowsEverything() throws Exception {
        JsonNode w = ws("ws_legacy", "clinician");
        assertThat(w.get("facilityType").asString()).isEqualTo("hospital");
        assertThat(list(w.get("services"))).contains("inpatient", "pharmacy_dispensing", "laboratory", "imaging", "consultation");
        assertThat(list(w.at("/mobile/screens"))).contains("emar", "inbox", "queue", "labWorklist", "pharmacyQueue", "encounter");
        assertThat(list(w.at("/mobile/tabs"))).containsExactly("home", "patients", "tasks", "inbox", "more");
        assertThat(list(w.get("commonServices"))).contains("staff_hr", "billing", "health_chats", "settings", "reports", "notifications", "profile");
    }

    @Test
    void pharmacyHidesWardsAndShowsPharmacy() throws Exception {
        JsonNode ph = ws("ws_pharm", "pharmacist");
        assertThat(list(ph.at("/mobile/screens"))).contains("pharmacyQueue", "worklist").doesNotContain("emar", "wristbandIssue", "queue", "inbox", "labWorklist");
        assertThat(list(ph.at("/mobile/queues"))).containsExactly("pharmacy");
        assertThat(list(ph.get("home"))).startsWith("s_dispense", "s_verifyStat");
        assertThat(list(ph.at("/mobile/tabs"))).doesNotContain("inbox");
        JsonNode nurse = ws("ws_pharm", "triage_nurse");
        assertThat(list(nurse.at("/mobile/screens"))).doesNotContain("emar", "triage", "queue");
        assertThat(list(nurse.get("home"))).isEmpty();
        JsonNode admin = ws("ws_pharm", "admin");
        assertThat(admin.at("/web/landing").asString()).isEqualTo("dash-pharmacy");
        assertThat(list(admin.at("/web/screens"))).contains("dash-pharmacy", "desk-pharmacy", "billing", "hr-management", "facility-settings", "reports")
                .doesNotContain("ipd", "desk-admission", "lab", "radiology", "triage");
        JsonNode asst = ws("ws_pharm", "pharmacy_assistant");
        assertThat(list(asst.at("/mobile/screens"))).contains("pharmacyQueue").doesNotContain("emar", "patients");
        assertThat(list(asst.get("home"))).containsExactly("s_dispense", "s_counterSales").doesNotContain("s_verifyStat");
    }

    @Test
    void labAndDiagnosticCentres() throws Exception {
        JsonNode lab = ws("ws_lab", "lab_technician");
        assertThat(list(lab.at("/mobile/screens"))).contains("labWorklist", "wristbandScan").doesNotContain("emar", "pharmacyQueue");
        assertThat(list(lab.at("/mobile/queues"))).containsExactly("lab");
        assertThat(list(lab.get("home"))).contains("s_collect", "s_toRelease");
        JsonNode diag = ws("ws_diag", "admin");
        assertThat(list(diag.at("/web/screens"))).contains("dash-laboratory", "dash-imaging", "lab", "radiology").doesNotContain("ipd", "pharmacy");
        assertThat(list(diag.at("/mobile/queues"))).contains("lab", "imaging", "cashier").doesNotContain("admission", "pharmacy");
        assertThat(list(ws("ws_diag", "radiographer").get("home"))).containsExactly("s_urgentStudies");
    }

    @Test
    void clinicOrdersClinicianHome() throws Exception {
        JsonNode c = ws("ws_clinic", "clinician");
        assertThat(list(c.at("/mobile/screens"))).contains("inbox", "queue", "encounter").doesNotContain("emar", "pharmacyQueue", "wristbandIssue");
        assertThat(list(c.get("home"))).doesNotContain("s_handover").startsWith("s_criticalResults", "s_todayClinic", "s_toSign");
    }

    @Test
    void rolesEtagAndIsolation() throws Exception {
        get("/api/v1/platform/workspace?facilityId=ws_pharm", login(A, "patient")).andExpect(status().isForbidden());
        get("/api/v1/platform/workspace?facilityId=ws_pharm", login(A, "fhir_partner")).andExpect(status().isForbidden());
        get("/api/v1/platform/workspace", login(A, "clinician")).andExpect(status().isBadRequest());
        get("/api/v1/platform/workspace?facilityId=nope", login(A, "clinician")).andExpect(status().isNotFound());
        get("/api/v1/platform/workspace?facilityId=ws_pharm", login(B, "admin")).andExpect(status().isNotFound());   // RLS: another tenant's facility does not exist
        get("/api/v1/platform/facilities/ws_pharm/services", login(B, "admin")).andExpect(status().isNotFound());
        String etag = get("/api/v1/platform/workspace?facilityId=ws_lab", login(A, "lab_technician")).andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");
        assertThat(etag).isNotBlank();
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/platform/workspace?facilityId=ws_lab").header("If-None-Match", etag).with(login(A, "lab_technician")))
                .andExpect(status().isNotModified());
        // another role sees another workspace, so another validator
        String other = get("/api/v1/platform/workspace?facilityId=ws_lab", login(A, "admin")).andReturn().getResponse().getHeader("ETag");
        assertThat(other).isNotEqualTo(etag);
    }

    @Test
    void adminChangesServicesAuditedAndHidingNeverBlocks() throws Exception {
        var admin = login(A, "admin");
        get("/api/v1/platform/facilities/ws_put/services", login(A, "pharmacist")).andExpect(status().isForbidden());
        sendMatch("PUT", "/api/v1/platform/facilities/ws_put/services", login(A, "clinician"), "{\"services\":[]}", "k-forbidden", 1).andExpect(status().isForbidden());
        JsonNode cur = json(get("/api/v1/platform/facilities/ws_put/services", admin).andExpect(status().isOk()).andExpect(header().exists("ETag")));
        long v = cur.get("version").asLong();
        assertThat(list(cur.get("typeDefaults"))).contains("inpatient");
        assertThat(cur.get("available").size()).isGreaterThan(15);
        String body = "{\"facilityType\":\"pharmacy\",\"services\":[\"pharmacy_dispensing\",\"billing\"],\"reason\":\"owner wants a shop-only view\"}";
        send("PUT", "/api/v1/platform/facilities/ws_put/services", admin, body, "k1").andExpect(status().isBadRequest());               // no If-Match
        sendMatch("PUT", "/api/v1/platform/facilities/ws_put/services", admin, body, null, v).andExpect(status().isBadRequest());       // no Idempotency-Key
        sendMatch("PUT", "/api/v1/platform/facilities/ws_put/services", admin, "{\"services\":[\"wards\"]}", "k-bad", v).andExpect(status().isBadRequest());
        sendMatch("PUT", "/api/v1/platform/facilities/ws_put/services", admin, body, "k-stale", v + 7).andExpect(status().isPreconditionFailed());
        int auditBefore = OWNER.queryForObject("select count(*) from governance.audit_entry where tenant_id = 'ten_a' and action = 'UPDATE_FACILITY' and entity_id = 'facility:ws_put'", Integer.class);
        JsonNode saved = json(sendMatch("PUT", "/api/v1/platform/facilities/ws_put/services", admin, body, "k1", v).andExpect(status().isOk()));
        assertThat(saved.get("version").asLong()).isEqualTo(v + 1);
        assertThat(saved.get("facilityType").asString()).isEqualTo("pharmacy");
        assertThat(list(saved.get("services"))).containsExactly("pharmacy_dispensing");   // common services are never stored
        // idempotent replay answers the current state; the same key with another request is a conflict
        sendMatch("PUT", "/api/v1/platform/facilities/ws_put/services", admin, body, "k1", v).andExpect(status().isOk());
        sendMatch("PUT", "/api/v1/platform/facilities/ws_put/services", admin, "{\"services\":[\"laboratory\"]}", "k1", v).andExpect(status().isConflict());
        assertThat(OWNER.queryForObject("select count(*) from governance.audit_entry where tenant_id = 'ten_a' and action = 'UPDATE_FACILITY' and entity_id = 'facility:ws_put'", Integer.class))
                .isEqualTo(auditBefore + 1);
        assertThat(OWNER.queryForObject("select count(*) from platform.outbox_events where tenant_id = 'ten_a' and aggregate_id = 'ws_put' and event_type = 'platform.facility.services_changed'", Integer.class))
                .isEqualTo(1);
        assertThat(list(ws("ws_put", "clinician").at("/mobile/screens"))).doesNotContain("emar", "inbox");
        // HIDE, NEVER BLOCK: the inpatient endpoints still answer per RBAC at that tenant
        get("/api/v1/inpatient-acute/admissions", login(A, "clinician")).andExpect(status().isOk());
        get("/api/v1/inpatient-acute/admissions", login(A, "pharmacist")).andExpect(status().isForbidden());
        // nothing deleted: turning everything back on restores the full workspace
        sendMatch("PUT", "/api/v1/platform/facilities/ws_put/services", admin,
                "{\"facilityType\":\"hospital\",\"services\":[\"consultation\",\"inpatient\",\"triage\"]}", "k2", v + 1).andExpect(status().isOk());
        assertThat(list(ws("ws_put", "clinician").at("/mobile/screens"))).contains("emar", "inbox");
    }
}
