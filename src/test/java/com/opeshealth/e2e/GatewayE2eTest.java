package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/** Module 53 remainders (D400-D409): gateway configuration records (secret REFERENCES only), fail-closed ping, append-only masked gateway log. */
class GatewayE2eTest extends E2eBase {
    static final String G = "/api/v1/revenue-cycle/payment-gateways";
    static final String L = "/api/v1/revenue-cycle/gateway-logs";
    static final String W = "ten_gw";

    static {
        OWNER.update("insert into platform.tenants (tenant_id, display_name) values ('ten_gw', 'Tenant GW') on conflict do nothing");
        for (String f : MODULE_FLAGS) OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('ten_gw', ?, true) on conflict (tenant_id, flag) do update set enabled = true", f);
    }

    private final RequestPostProcessor admin = login(W, "admin");
    private final RequestPostProcessor clinician = login(W, "clinician");
    private final RequestPostProcessor saas = login(W, "saas_admin");

    static String body(String provider, String env, String extra) {
        return "{\"provider\":\"" + provider + "\",\"environment\":\"" + env + "\",\"apiEndpoint\":\"https://sandbox.example.test/v1\",\"merchantCode\":\"SYNTH-1\",\"callbackWebhookUrl\":\"https://hook.example.test/cb\",\"scopes\":[\"hospital_collection\"]" + extra + "}";
    }

    @Test
    void configurePingFailClosedAndIsolation() throws Exception {
        assertThat(owned("select count(*) from revenue_cycle.payment_gateway where tenant_id = 'ten_gw'")).isZero();   // nothing seeded
        // role BEFORE body validation
        post(G, clinician, "{}", "gw-role").andExpect(status().isForbidden());
        post(G, admin, "{}", "gw-bad").andExpect(status().isBadRequest());
        post(G, admin, body("MTN MoMo", "sandbox", ""), null).andExpect(status().isBadRequest());                          // Idempotency-Key required
        post(G, admin, body("Stripe", "sandbox", ""), "gw-prov").andExpect(status().isBadRequest());
        post(G, admin, body("MTN MoMo", "sandbox", ",\"primaryKeyRef\":\"sk live abc 123!\""), "gw-rawkey").andExpect(status().isBadRequest());   // a key value is not a reference
        post(G, admin, body("MTN MoMo", "sandbox", "").replace("https://sandbox", "http://sandbox"), "gw-http").andExpect(status().isBadRequest());
        post(G, admin, body("MTN MoMo", "sandbox", "").replace("[\"hospital_collection\"]", "[]"), "gw-scope").andExpect(status().isBadRequest());   // at least one scope

        JsonNode g = json(post(G, admin, body("MTN MoMo", "sandbox", ""), "gw-1").andExpect(status().isCreated()));
        String id = g.get("id").asString();
        assertThat(g.get("isActive").asBoolean()).isFalse();            // starts inactive
        assertThat(g.get("currency").asString()).isEqualTo("XAF");
        assertThat(json(post(G, admin, body("MTN MoMo", "sandbox", ""), "gw-1")).get("id").asString()).isEqualTo(id);   // replay
        post(G, admin, body("MTN MoMo", "sandbox", ",\"merchantCode\":\"OTHER\""), "gw-1").andExpect(status().isConflict());   // same key, different body
        post(G, admin, body("MTN MoMo", "sandbox", ""), "gw-dup").andExpect(status().isBadRequest());                      // one per provider+environment

        // activation needs a key REFERENCE; the reference is stored, no secret column exists
        send("PUT", G + "/" + id, admin, "{\"version\":1,\"isActive\":true}", null).andExpect(status().isBadRequest());
        JsonNode up = json(send("PUT", G + "/" + id, admin, "{\"version\":1,\"isActive\":true,\"primaryKeyRef\":\"momo/sandbox/primary\"}", null).andExpect(status().isOk()));
        assertThat(up.get("isActive").asBoolean()).isTrue();
        assertThat(up.get("primaryKeyRef").asString()).isEqualTo("momo/sandbox/primary");
        assertThat(up.get("version").asLong()).isEqualTo(2);
        send("PUT", G + "/" + id, admin, "{\"version\":1,\"merchantCode\":\"stale\"}", null).andExpect(status().isConflict());
        assertThat(owned("select count(*) from information_schema.columns where table_schema = 'revenue_cycle' and table_name = 'payment_gateway' and column_name ~ '(secret|password|api_key|token)$'")).isZero();

        // ping FAILS CLOSED: offline, persisted, no provider contacted
        JsonNode ping = json(post(G + "/" + id + "/ping", admin, null, null).andExpect(status().isOk()));
        assertThat(ping.get("status").asString()).isEqualTo("offline");
        assertThat(ping.get("gateway").get("lastPingStatus").asString()).isEqualTo("offline");
        assertThat(ping.has("latencyMs")).isFalse();                       // TS random latency not ported
        post(G + "/" + id + "/ping", clinician, null, null).andExpect(status().isForbidden());
        post(G + "/nope/ping", admin, null, null).andExpect(status().isNotFound());
        // a gateway with no credential reference is also offline (never reaches the port)
        JsonNode om = json(post(G, admin, body("Orange Money", "production", ""), "gw-om").andExpect(status().isCreated()));
        assertThat(json(post(G + "/" + om.get("id").asString() + "/ping", admin, null, null)).get("reason").asString()).contains("no credential reference");

        // reads: admin|saas_admin only
        assertThat(json(get(G, saas).andExpect(status().isOk())).get("items").size()).isEqualTo(2);
        get(G, clinician).andExpect(status().isForbidden());
        get(G + "/" + id, saas).andExpect(status().isOk());

        // gateway log: append-only, phone masked, snippet truncated, newest first
        String log = "{\"provider\":\"MTN MoMo\",\"scope\":\"hospital_collection\",\"endpoint\":\"/requesttopay\",\"httpStatus\":202,\"phone\":\"+237 670 23 89 01\",\"amount\":15000,\"reference\":\"R-1\",\"transactionStatus\":\"SUCCESSFUL\",\"rawResponseSnippet\":\""
                + "x".repeat(900) + "\"}";
        post(L, clinician, "{}", "lg-role").andExpect(status().isForbidden());
        post(L, admin, log.replace("\"httpStatus\":202", "\"httpStatus\":99"), "lg-bad").andExpect(status().isBadRequest());
        post(L, admin, log.replace("\"amount\":15000", "\"amount\":-1"), "lg-neg").andExpect(status().isBadRequest());
        JsonNode l1 = json(post(L, admin, log, "lg-1").andExpect(status().isCreated()));
        assertThat(l1.get("phone").asString()).isEqualTo("+*** *** ** *9 01");
        assertThat(l1.get("rawResponseSnippet").asString()).hasSize(500);
        assertThat(json(post(L, admin, log, "lg-1")).get("id").asString()).isEqualTo(l1.get("id").asString());   // replay
        post(L, admin, log.replace("R-1", "R-2"), "lg-2").andExpect(status().isCreated());
        JsonNode page = json(get(L + "?limit=1", saas).andExpect(status().isOk()));
        assertThat(page.get("items").get(0).get("reference").asString()).isEqualTo("R-2");
        assertThat(page.get("nextCursor").isNull()).isFalse();
        assertThat(json(get(L + "?limit=1&cursor=" + page.get("nextCursor").asString(), saas)).get("items").get(0).get("reference").asString()).isEqualTo("R-1");
        assertThat(owned("select count(*) from revenue_cycle.gateway_log where tenant_id = 'ten_gw' and phone_masked like '%670%'")).isZero();   // full number never stored
        JdbcTemplate app = new JdbcTemplate(new DriverManagerDataSource(PG.getJdbcUrl("e2e_login", "postgres"), "e2e_login", "x"));
        assertThatThrownBy(() -> app.update("update revenue_cycle.gateway_log set amount_xaf = 1")).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> app.update("delete from revenue_cycle.gateway_log")).rootCause().hasMessageContaining("permission denied");
        assertThat(owned("select count(*) from platform.outbox_events where tenant_id = 'ten_gw' and event_type like 'revenue_cycle.gateway%'")).isGreaterThanOrEqualTo(5);

        // tenant B: flag OFF => 404; ON => RLS shows nothing of tenant GW
        RequestPostProcessor bAdmin = login(B, "admin");
        get(G, bAdmin).andExpect(status().isNotFound());
        OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('ten_b','api.revenue_cycle',true) on conflict (tenant_id, flag) do update set enabled = true");
        try {
            assertThat(json(get(G, bAdmin).andExpect(status().isOk())).get("items")).isEmpty();
            assertThat(json(get(L, bAdmin).andExpect(status().isOk())).get("items")).isEmpty();
            get(G + "/" + id, bAdmin).andExpect(status().isNotFound());
            post(G + "/" + id + "/ping", bAdmin, null, null).andExpect(status().isNotFound());
        } finally {
            OWNER.update("delete from platform.tenant_feature_flags where tenant_id = 'ten_b' and flag = 'api.revenue_cycle'");
        }
    }
}
