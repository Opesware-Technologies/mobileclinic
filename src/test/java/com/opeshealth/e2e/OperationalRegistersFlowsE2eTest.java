package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Second half of the registers (D602) over real HTTP: mortuary release verified before a visitor exits; own tenant (ten_reg3) so shared-database counts of other classes are untouched. */
class OperationalRegistersFlowsE2eTest extends E2eBase {
    static final String T = "ten_reg3", OFF = "ten_reg3off";

    static {
        for (String t : new String[] {T, OFF}) OWNER.update("insert into platform.tenants (tenant_id, display_name) values (?, ?) on conflict do nothing", t, t);
        for (String m : new String[] {"patient_transport", "ambulance_fleet", "mortuary", "visitor_security"})
            OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values (?, ?, true) on conflict (tenant_id, flag) do update set enabled = true", T, "api." + m);
    }

    private final RequestPostProcessor admin = login(T, "admin");
    private final RequestPostProcessor clinician = login(T, "clinician");

    @Test
    void visitorCannotExitWithAMortuaryReleaseThatIsNotVerifiedAndEveryModuleIsFlagGated() throws Exception {
        post("/api/v1/mortuary/catalogue", admin, "{\"code\":\"body\",\"name\":\"Body\"}", "q-1").andExpect(status().isCreated());
        post("/api/v1/visitor-security/catalogue", admin, "{\"code\":\"family\",\"name\":\"Family pass\",\"requiresReleaseCheck\":true}", "q-2").andExpect(status().isCreated());
        post("/api/v1/mortuary/catalogue", clinician, "{\"code\":\"x\",\"name\":\"X\"}", "q-3").andExpect(status().isForbidden());
        String body = json(post("/api/v1/mortuary/records", clinician, "{\"kind\":\"body\",\"title\":\"Case 1\"}", "q-4").andExpect(status().isCreated())).get("id").asString();
        String visit = json(post("/api/v1/visitor-security/records", clinician, "{\"kind\":\"family\",\"title\":\"Family 1\",\"linkedRecordId\":\"" + body + "\"}", "q-5").andExpect(status().isCreated())).get("id").asString();
        for (String s : new String[] {"pass_issued", "access_checked"}) post("/api/v1/visitor-security/records/" + visit + "/transitions", clinician, "{\"to\":\"" + s + "\"}", null).andExpect(status().isOk());
        post("/api/v1/visitor-security/records/" + visit + "/transitions", clinician, "{\"to\":\"exited\"}", null).andExpect(status().isBadRequest());
        for (String s : new String[] {"stored", "release_verified"}) post("/api/v1/mortuary/records/" + body + "/transitions", clinician, "{\"to\":\"" + s + "\"}", null).andExpect(status().isOk());
        post("/api/v1/visitor-security/records/" + visit + "/transitions", clinician, "{\"to\":\"exited\"}", null).andExpect(status().isOk());
        assertThat(json(get("/api/v1/visitor-security/records/" + visit + "/history", admin).andExpect(status().isOk())).get("items")).hasSize(4);
        // the mortuary record is not reachable through another module's URL, nor by another tenant
        get("/api/v1/visitor-security/records/" + body, admin).andExpect(status().isNotFound());
        get("/api/v1/mortuary/records/" + body, login(OFF, "admin")).andExpect(status().isNotFound());
        for (String m : new String[] {"patient-transport", "ambulance-fleet", "mortuary", "visitor-security"}) get("/api/v1/" + m + "/records", login(OFF, "admin")).andExpect(status().isNotFound());
        post("/api/v1/ambulance-fleet/catalogue", admin, "{\"code\":\"call\",\"name\":\"Call\"}", "q-6").andExpect(status().isCreated());
        String call = json(post("/api/v1/ambulance-fleet/records", admin, "{\"kind\":\"call\",\"title\":\"Call 1\"}", "q-7").andExpect(status().isCreated())).get("id").asString();
        post("/api/v1/ambulance-fleet/records/" + call + "/transitions", admin, "{\"to\":\"on_scene\"}", null).andExpect(status().isBadRequest());
        assertThat(json(get("/api/v1/ambulance-fleet/reports/status-times", admin).andExpect(status().isOk())).get("items")).hasSize(1);
    }
}
