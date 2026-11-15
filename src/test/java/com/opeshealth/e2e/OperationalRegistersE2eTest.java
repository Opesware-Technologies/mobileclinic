package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/**
 * Operational registers (D600) over real HTTP, real security chain and PostgreSQL as the NOBYPASSRLS role. Runs in its OWN tenant (ten_reg, with a second tenant ten_reg2 as the
 * attacker) so it cannot disturb the counts other E2E classes assert on in the shared database (CI re-runs the classes in reverse order).
 */
class OperationalRegistersE2eTest extends E2eBase {
    static final String R = "ten_reg", R2 = "ten_reg2", NOFLAG = "ten_regoff";

    static {
        for (String t : new String[] {R, R2, NOFLAG}) OWNER.update("insert into platform.tenants (tenant_id, display_name) values (?, ?) on conflict do nothing", t, t);
        for (String t : new String[] {R, R2}) for (String m : new String[] {"medical_waste", "facility_preparedness", "staff_learning", "medical_education"})
            OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values (?, ?, true) on conflict (tenant_id, flag) do update set enabled = true", t, "api." + m);
    }

    private final RequestPostProcessor admin = login(R, "admin");
    private final RequestPostProcessor clinician = login(R, "clinician");
    private final RequestPostProcessor saas = login(R, "saas_admin");

    @Test
    void wasteFlowFromSegregationToSignedManifestWithTimesReportsAndIsolation() throws Exception {
        String b = "/api/v1/medical-waste";
        post(b + "/catalogue", admin, "{\"code\":\"sharps\",\"name\":\"Sharps\",\"fields\":[{\"name\":\"bags\",\"type\":\"number\",\"required\":true}]}", "reg-t1").andExpect(status().isCreated());
        // the same Idempotency-Key replays the same type, nothing duplicates
        post(b + "/catalogue", admin, "{\"code\":\"sharps\",\"name\":\"Sharps\",\"fields\":[{\"name\":\"bags\",\"type\":\"number\",\"required\":true}]}", "reg-t1").andExpect(status().isCreated());
        assertThat(owned("select count(*) from hospital_operations.register_record_type where tenant_id = ? and module = 'medical_waste'", R)).isEqualTo(1);
        JsonNode rec = json(post(b + "/records", clinician, "{\"kind\":\"sharps\",\"title\":\"Ward 2 bin\",\"quantity\":6.5,\"unit\":\"kg\",\"payload\":{\"bags\":4}}", "reg-r1").andExpect(status().isCreated()));
        String id = rec.get("id").asString();
        assertThat(rec.get("status").asString()).isEqualTo("segregated");
        for (String to : new String[] {"collected", "stored", "disposed", "manifest_signed"})
            post(b + "/records/" + id + "/transitions", clinician, "{\"to\":\"" + to + "\"}", null).andExpect(status().isOk());
        JsonNode hist = json(get(b + "/records/" + id + "/history", saas).andExpect(status().isOk()));
        assertThat(hist.get("items")).hasSize(5);
        JsonNode sum = json(get(b + "/reports/summary", saas).andExpect(status().isOk()));
        assertThat(sum.get("groups").get(0).get("totalQuantity").asDouble()).isEqualTo(6.5);
        assertThat(json(get(b + "/reports/status-times", saas).andExpect(status().isOk())).get("items").get(0).get("transitions")).hasSize(5);
        // closed record: edit refused
        send("PUT", b + "/records/" + id, clinician, "{\"title\":\"x\",\"payload\":{\"bags\":1},\"version\":5}", null).andExpect(status().isBadRequest());
        // the event outbox holds ids only
        assertThat(owned("select count(*) from platform.outbox_events where tenant_id = ? and event_type = 'medical_waste.record.status_changed'", R)).isEqualTo(4);
        assertThat(owned("select count(*) from platform.outbox_events where tenant_id = ? and payload::text like '%Ward 2%'", R)).isZero();
        // another tenant (all flags ON) gets neither the record nor its history, and cannot move it
        RequestPostProcessor other = login(R2, "admin");
        get(b + "/records/" + id, other).andExpect(status().isNotFound());
        get(b + "/records/" + id + "/history", other).andExpect(status().isNotFound());
        post(b + "/records/" + id + "/transitions", other, "{\"to\":\"collected\"}", null).andExpect(status().isNotFound());
        assertThat(json(get(b + "/records", other).andExpect(status().isOk())).get("items")).isEmpty();
        // roles: saas_admin may read but not write; clinician may not manage the catalogue; patient reads nothing
        post(b + "/records", saas, "{\"kind\":\"sharps\",\"title\":\"x\",\"payload\":{\"bags\":1}}", "reg-r2").andExpect(status().isForbidden());
        post(b + "/catalogue", clinician, "{\"code\":\"c2\",\"name\":\"C2\"}", "reg-t2").andExpect(status().isForbidden());
        get(b + "/records", login(R, "patient")).andExpect(status().isForbidden());
    }

    @Test
    void utilityReadingOutsideTheClinicsLimitIsFlaggedAndEveryModuleIsFlagGated() throws Exception {
        String b = "/api/v1/facility-preparedness";
        post(b + "/catalogue", admin, "{\"code\":\"generator-fuel\",\"name\":\"Generator fuel\",\"flow\":[\"check_scheduled\",\"reading_recorded\"],\"minValue\":20,\"maxValue\":100}", "reg-f1").andExpect(status().isCreated());
        String id = json(post(b + "/records", clinician, "{\"kind\":\"generator-fuel\",\"title\":\"Morning check\",\"quantity\":12,\"unit\":\"l\"}", "reg-f2").andExpect(status().isCreated())).get("id").asString();
        assertThat(json(get(b + "/records/" + id, clinician).andExpect(status().isOk())).get("flagged").asBoolean()).isTrue();
        assertThat(json(get(b + "/records?flagged=true", clinician).andExpect(status().isOk())).get("items")).hasSize(1);
        assertThat(owned("select count(*) from platform.outbox_events where tenant_id = ? and event_type = 'facility_preparedness.record.out_of_range'", R)).isEqualTo(1);
        post(b + "/records/" + id + "/transitions", clinician, "{\"to\":\"reading_recorded\"}", null).andExpect(status().isOk());
        post(b + "/records/" + id + "/transitions", clinician, "{\"to\":\"reading_recorded\"}", null).andExpect(status().isBadRequest());
        // a tenant without the flags: 404 on every module
        RequestPostProcessor off = login(NOFLAG, "admin");
        for (String m : new String[] {"medical-waste", "facility-preparedness", "staff-learning", "medical-education"}) get("/api/v1/" + m + "/records", off).andExpect(status().isNotFound());
    }

    @Test
    void trainingAndEducationRegistersRunTheirOwnFlows() throws Exception {
        post("/api/v1/staff-learning/catalogue", admin, "{\"code\":\"mandatory\",\"name\":\"Mandatory training\"}", "reg-s1").andExpect(status().isCreated());
        String id = json(post("/api/v1/staff-learning/records", admin, "{\"kind\":\"mandatory\",\"title\":\"Course for staff 7\",\"subjectRef\":\"staff-7\"}", "reg-s2").andExpect(status().isCreated())).get("id").asString();
        post("/api/v1/staff-learning/records/" + id + "/transitions", admin, "{\"to\":\"certified\"}", null).andExpect(status().isBadRequest());   // assessed is not optional
        post("/api/v1/staff-learning/records/" + id + "/transitions", admin, "{\"to\":\"completed\"}", null).andExpect(status().isOk());
        post("/api/v1/medical-education/catalogue", admin, "{\"code\":\"rotation\",\"name\":\"Rotation\"}", "reg-e1").andExpect(status().isCreated());
        String rid = json(post("/api/v1/medical-education/records", admin, "{\"kind\":\"rotation\",\"title\":\"Resident rotation\"}", "reg-e2").andExpect(status().isCreated())).get("id").asString();
        get("/api/v1/staff-learning/records/" + rid, admin).andExpect(status().isNotFound());   // not reachable through another module's URL
        assertThat(json(get("/api/v1/medical-education/records/" + rid, admin).andExpect(status().isOk())).get("status").asString()).isEqualTo("rotation_scheduled");
    }
}
