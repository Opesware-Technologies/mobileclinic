package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/** G1 module 8 over real HTTP (real security chain, PostgreSQL as the NOBYPASSRLS role): the verbal-order co-sign rule and the UNSET behaviour of the co-signature window and of the catalogues. Synthetic data only. */
class VerbalOrderE2eTest extends RxE2eBase {
    static final String T = "ten_vo";
    static final String B = "/api/v1/orders-medication";

    static {
        OWNER.update("insert into platform.tenants (tenant_id, display_name) values ('ten_vo', 'Tenant VO') on conflict do nothing");
        for (String f : MODULE_FLAGS) OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('ten_vo', ?, true) on conflict (tenant_id, flag) do update set enabled = true", f);
    }

    private final RequestPostProcessor recorder = login(T, "clinician", "u-recorder");
    private final RequestPostProcessor prescriber = login(T, "clinician", "u-prescriber");
    private final RequestPostProcessor admin = login(T, "admin");

    @Test
    void onlyTheNamedPrescriberCosignsAndNothingIsFlaggedWhileTheWindowIsUnset() throws Exception {
        assertThat(json(get(B + "/order-sets", admin).andExpect(status().isOk())).get("items")).isEmpty();      // catalogue starts empty
        assertThat(json(get(B + "/cds-rules", admin).andExpect(status().isOk())).get("items")).isEmpty();
        assertThat(json(get(B + "/ordering-settings", admin).andExpect(status().isOk())).get("items")).isEmpty(); // settings UNSET

        String body = "{\"facilityId\":\"fac_a\",\"patientId\":\"pat-1\",\"channel\":\"telephone\",\"orderText\":\"synthetic order text\",\"prescriberId\":\"u-prescriber\",\"readBack\":true}";
        post(B + "/verbal-orders", admin, body, "vo-0").andExpect(status().isForbidden());                       // role before body
        post(B + "/verbal-orders", recorder, body.replace("true", "false"), "vo-1").andExpect(status().isBadRequest());   // read-back required
        JsonNode v = json(post(B + "/verbal-orders", recorder, body, "vo-2").andExpect(status().isCreated()));
        assertThat(v.get("state").asString()).isEqualTo("recorded");
        assertThat(v.get("overdue").isNull()).isTrue();                                                          // window UNSET: never flagged
        String id = v.get("id").asString();
        long ver = v.get("version").asLong();

        sendIfMatch("POST", B + "/verbal-orders/" + id + "/cosignature", recorder, null, null, ver).andExpect(status().isForbidden());   // the recorder cannot co-sign
        sendIfMatch("POST", B + "/verbal-orders/" + id + "/cosignature", prescriber, null, null, ver + 5).andExpect(status().isPreconditionFailed());
        JsonNode c = json(sendIfMatch("POST", B + "/verbal-orders/" + id + "/cosignature", prescriber, null, null, ver).andExpect(status().isOk()));
        assertThat(c.get("state").asString()).isEqualTo("cosigned");
        assertThat(c.get("decidedBy").asString()).isEqualTo("u-prescriber");
        sendIfMatch("POST", B + "/verbal-orders/" + id + "/cosignature", prescriber, null, null, c.get("version").asLong()).andExpect(status().isConflict());

        // setting the window is admin-only and versioned (If-Match 0 while UNSET); the order is then evaluated against it
        sendIfMatch("PUT", B + "/ordering-settings/verbal_order_cosign_hours", recorder, "{\"value\":24}", null, 0).andExpect(status().isForbidden());
        sendIfMatch("PUT", B + "/ordering-settings/verbal_order_cosign_hours", admin, "{\"value\":24}", null, 0).andExpect(status().isOk());
        assertThat(json(get(B + "/verbal-orders/" + id, admin).andExpect(status().isOk())).get("overdue").asBoolean()).isFalse();
    }
}
