package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.WebhookSignatures;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Public provider callback receivers on real PostgreSQL (forced RLS): authenticity before anything is read, identical answers for unknown tenant / flag off / unknown collection,
 * signatures bound to tenant + resource (no cross-tenant replay), receipt de-duplication. Tenant A has the flag ON, tenant B OFF. Synthetic secrets only.
 */
class ProviderCallbacksE2eTest extends E2eBase {
    static final String PAY = "/api/v1/provider-callbacks/payments/", MSG = "/api/v1/provider-callbacks/messaging/";
    static final String PSEC = E2eFakes.TEST_SECRETS.get("OPES_PAYMENTS_WEBHOOK_SECRET");

    @Test
    void paymentCallbacksAuthenticateBeforeAnythingAndLeakNothing() throws Exception {
        // no credential, a wrong token, a malformed id: the same 401, nothing looked up
        mvc.perform(MockMvcRequestBuilders.post(PAY + A + "/c-1").content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(MockMvcRequestBuilders.post(PAY + A + "/c-1").param("sig", "00").content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(MockMvcRequestBuilders.put(PAY + A + "/c..1").param("sig", WebhookSignatures.urlToken(PSEC, "pay:" + A + ":c..1"))).andExpect(status().isUnauthorized());
        // a token minted for tenant A cannot be used on tenant B's path (or another collection)
        String tokA = WebhookSignatures.urlToken(PSEC, "pay:" + A + ":c-1");
        mvc.perform(MockMvcRequestBuilders.post(PAY + B + "/c-1").param("sig", tokA).content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(MockMvcRequestBuilders.post(PAY + A + "/c-2").param("sig", tokA).content("{}")).andExpect(status().isUnauthorized());
        // timestamped relay signature: bound to tenant + collection, stale timestamps refused
        long now = Instant.now().getEpochSecond();
        String hs = WebhookSignatures.signTimestamped(PSEC, now, "pay:" + A + ":c-1", "{}");
        mvc.perform(MockMvcRequestBuilders.post(PAY + B + "/c-1").header("X-Opes-Timestamp", "" + now).header("X-Opes-Signature", hs).content("{}")).andExpect(status().isUnauthorized());
        String old = WebhookSignatures.signTimestamped(PSEC, now - 3600, "pay:" + A + ":c-1", "{}");
        mvc.perform(MockMvcRequestBuilders.post(PAY + A + "/c-1").header("X-Opes-Timestamp", "" + (now - 3600)).header("X-Opes-Signature", old).content("{}")).andExpect(status().isUnauthorized());
        // authentic, but flag OFF (B) and unknown collection (A): the same 404 body, so existence is not revealed
        String offBody = mvc.perform(MockMvcRequestBuilders.post(PAY + B + "/c-9").param("sig", WebhookSignatures.urlToken(PSEC, "pay:" + B + ":c-9")).content("{}"))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        String unknownBody = mvc.perform(MockMvcRequestBuilders.post(PAY + A + "/c-9").param("sig", WebhookSignatures.urlToken(PSEC, "pay:" + A + ":c-9")).content("{}"))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        for (String k : new String[] {"status", "title", "detail"}) assertThat(json(offBody).get(k)).as(k).isEqualTo(json(unknownBody).get(k));
        assertThat(OWNER.queryForObject("select count(*) from revenue_cycle.provider_webhook_event", Integer.class)).isZero();   // nothing recorded for unsettled callbacks
    }

    @Test
    void messagingReceiptsAreSignedAndDeduplicated() throws Exception {
        String smsSig = WebhookSignatures.urlToken(E2eFakes.TEST_SECRETS.get("OPES_SMS_WEBHOOK_SECRET"), "sms:" + A);
        mvc.perform(MockMvcRequestBuilders.post(MSG + "sms/" + A).contentType(MediaType.APPLICATION_FORM_URLENCODED).content("id=x&status=Success")).andExpect(status().isUnauthorized());
        mvc.perform(MockMvcRequestBuilders.post(MSG + "sms/" + B).param("sig", smsSig).contentType(MediaType.APPLICATION_FORM_URLENCODED).content("id=x&status=Success")).andExpect(status().isUnauthorized());

        String body = "{\"entry\":[{\"changes\":[{\"value\":{\"statuses\":[{\"id\":\"wamid.e2e-unknown\",\"status\":\"delivered\",\"timestamp\":\"1\"}]}}]}]}";
        String sig = "sha256=" + WebhookSignatures.hmacHex(E2eFakes.TEST_SECRETS.get("OPES_WHATSAPP_APP_SECRET"), body.getBytes(StandardCharsets.UTF_8));
        mvc.perform(MockMvcRequestBuilders.post(MSG + "whatsapp/" + A).header("X-Hub-Signature-256", "sha256=00").content(body)).andExpect(status().isUnauthorized());
        var first = json(mvc.perform(MockMvcRequestBuilders.post(MSG + "whatsapp/" + A).header("X-Hub-Signature-256", sig).content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(first.get("applied").asInt()).isZero();   // unknown provider reference: stored, creates no state
        var again = json(mvc.perform(MockMvcRequestBuilders.post(MSG + "whatsapp/" + A).header("X-Hub-Signature-256", sig).content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(again.get("duplicates").asInt()).isEqualTo(1);
        mvc.perform(MockMvcRequestBuilders.post(MSG + "whatsapp/" + B).header("X-Hub-Signature-256", sig).content(body)).andExpect(status().isNotFound());   // flag OFF for B
    }

    private static tools.jackson.databind.JsonNode json(String s) { return JSON.readTree(s); }
}
