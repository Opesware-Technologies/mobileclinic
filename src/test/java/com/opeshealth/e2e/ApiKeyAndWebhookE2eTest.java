package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.WebhookDispatcher;
import com.opeshealth.platform.domain.WebhookSignature;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/** Scenarios 4 and 5: the API-key path (client, key, product scope, revocation) and webhook fan-out through the fake HTTP port. */
class ApiKeyAndWebhookE2eTest extends E2eBase {
    @Autowired WebhookDispatcher dispatcher;

    private final RequestPostProcessor admin = login(A, "admin");

    private String patient(String name, String phone, String key) throws Exception {
        return json(post("/api/v1/patient-access/patients", admin,
                "{\"facilityId\":\"fac_a\",\"fullName\":\"" + name + "\",\"age\":30,\"gender\":\"female\",\"phone\":\"" + phone + "\",\"village\":\"V\"}", key).andExpect(status().isCreated())).get("id").asString();
    }

    // ---------------------------------------------------------------- 4. API keys
    @Test
    void apiKeyReachesItsProductOnlyAndRevocationIs401() throws Exception {
        String pid = patient("Synthetic Keyed", "+237600000111", "e2e-key-pt");
        JsonNode client = json(post("/api/v1/platform/api-clients", admin, "{\"name\":\"Synthetic Partner\",\"facilityIds\":[\"fac_a\"]}", "e2e-client-1").andExpect(status().isCreated()));
        String clientId = client.get("id").asString();
        JsonNode issued = json(post("/api/v1/platform/api-clients/" + clientId + "/keys", admin,
                "{\"scopes\":[{\"product\":\"patient-health-id\",\"access\":\"read\"}],\"ttlDays\":30}", "e2e-key-1").andExpect(status().isCreated()));
        String secret = issued.get("apiKey").asString();
        String keyId = issued.at("/key/id").asString();
        String auth = "ApiKey " + secret;

        // the product endpoint answers with NO login, only the key; and the key sees its tenant's data
        JsonNode page = json(mvc.perform(MockMvcRequestBuilders.get("/api/v1/patient-access/patients").header("Authorization", auth)).andExpect(status().isOk()));
        assertThat(page.get("items")).anyMatch(p -> pid.equals(p.get("id").asString()));
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/patient-access/patients/" + pid).header("Authorization", auth)).andExpect(status().isOk());
        // scope denial: read-only key cannot write its own product, and cannot touch another product or the platform surface
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/patient-access/patients").header("Authorization", auth).contentType("application/json").header("Idempotency-Key", "e2e-key-w")
                .content("{\"facilityId\":\"fac_a\",\"fullName\":\"X\",\"age\":1,\"gender\":\"male\",\"phone\":\"+237600000112\",\"village\":\"V\"}")).andExpect(status().isForbidden());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/outpatient-clinical/encounters").param("patientId", pid).header("Authorization", auth)).andExpect(status().isForbidden());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/revenue-cycle/invoices").header("Authorization", auth)).andExpect(status().isForbidden());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/platform/api-clients").header("Authorization", auth)).andExpect(status().isForbidden());
        // an unknown / malformed key is 401, never a fall-through to anything else
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/patient-access/patients").header("Authorization", "ApiKey opk_not-a-real-key")).andExpect(status().isUnauthorized());
        // no credentials at all is 401 as well
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/patient-access/patients")).andExpect(status().isUnauthorized());
        // the key never appears in storage
        assertThat(owned("select count(*) from platform.api_keys where cast(api_keys as text) like ?", "%" + secret + "%")).isZero();

        // revoke through the admin login, then the same key is dead
        post("/api/v1/platform/api-keys/" + keyId + "/revoke", admin, null, null).andExpect(status().is2xxSuccessful());
        mvc.perform(MockMvcRequestBuilders.get("/api/v1/patient-access/patients").header("Authorization", auth)).andExpect(status().isUnauthorized());

        // audit rows for the key lifecycle exist for tenant A only; tenant B cannot even reach the key admin API (flag OFF)
        assertThat(owned("select count(*) from platform.audit_log_entries where tenant_id = 'ten_a'")).isGreaterThanOrEqualTo(3);
        assertThat(owned("select count(*) from platform.audit_log_entries where tenant_id = 'ten_b'")).isZero();
        get("/api/v1/platform/api-clients", login(B, "admin")).andExpect(status().isNotFound());
        assertThat(owned("select count(*) from platform.api_usage_events where tenant_id = 'ten_a'")).isGreaterThanOrEqualTo(4);
    }

    // ---------------------------------------------------------------- 5. webhooks
    @Test
    void domainEventFansOutToTheSubscriptionThroughTheFakeHttpPort() throws Exception {
        E2eFakes.SENT.clear();
        JsonNode sub = json(post("/api/v1/platform/webhooks/subscriptions", admin,
                "{\"url\":\"https://hooks.example.com/e2e\",\"eventTypes\":[\"patient_access.patient.registered\"],\"description\":\"e2e\"}", "e2e-wh-1").andExpect(status().isCreated()));
        String subId = sub.at("/subscription/id").asString();
        String whSecret = sub.get("secret").asString();
        // a subscriber for a different event type must not receive it
        post("/api/v1/platform/webhooks/subscriptions", admin, "{\"url\":\"https://other.example.com/e2e\",\"eventTypes\":[\"patient_access.patient.archived\"]}", "e2e-wh-2").andExpect(status().isCreated());

        String pid = patient("Synthetic Hooked", "+237600000113", "e2e-wh-pt");
        WebhookDispatcher.Result r = dispatcher.runOnce(WebhookDispatcher.workerContext(A));
        assertThat(r.queued()).isGreaterThanOrEqualTo(1);
        assertThat(r.delivered()).isGreaterThanOrEqualTo(1);

        List<E2eFakes.Sent> mine = E2eFakes.SENT.stream().filter(s -> s.url().getHost().equals("hooks.example.com")).toList();
        assertThat(mine).hasSize(1);
        assertThat(E2eFakes.SENT.stream().filter(s -> s.url().getHost().equals("other.example.com"))).isEmpty();
        E2eFakes.Sent sent = mine.get(0);
        assertThat(sent.headers()).containsEntry("Opes-Event-Type", "patient_access.patient.registered");
        assertThat(WebhookSignature.verify(whSecret, sent.headers().get(WebhookSignature.HEADER), sent.body(), Instant.now(), Duration.ofMinutes(5))).isTrue();
        assertThat(sent.body()).contains(pid);
        // delivery is recorded and visible to the owner tenant; a second pass delivers nothing twice
        assertThat(json(get("/api/v1/platform/webhooks/deliveries?subscriptionId=" + subId, admin)).get("items").get(0).get("status").asString()).isEqualTo("delivered");
        dispatcher.runOnce(WebhookDispatcher.workerContext(A));
        assertThat(E2eFakes.SENT.stream().filter(s -> s.url().getHost().equals("hooks.example.com"))).hasSize(1);
        // tenant B has no subscriptions, no deliveries and no access
        get("/api/v1/platform/webhooks/subscriptions", login(B, "admin")).andExpect(status().isNotFound());
        assertThat(owned("select count(*) from platform.webhook_deliveries where tenant_id = 'ten_b'")).isZero();
        assertThat(dispatcher.runOnce(WebhookDispatcher.workerContext(B)).queued()).isZero();   // flag OFF: skipped entirely
    }
}
