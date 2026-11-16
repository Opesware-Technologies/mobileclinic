package com.opeshealth.e2e;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Shared helpers of the e2e tests that exercise the prescription order lifecycle (W1). */
abstract class RxE2eBase extends E2eBase {
    /** A write with an If-Match header (optimistic concurrency). */
    ResultActions sendIfMatch(String method, String url, RequestPostProcessor who, String body, String idemKey, long ifMatch) throws Exception {
        MockHttpServletRequestBuilder r = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request(org.springframework.http.HttpMethod.valueOf(method), url).header("If-Match", ifMatch);
        if (body != null) r.contentType(MediaType.APPLICATION_JSON).content(body);
        if (idemKey != null) r.header("Idempotency-Key", idemKey);
        if (who != null) r.with(who);
        return mvc.perform(r);
    }

    /**
     * W1 (D1018): the pharmacy worklist dispenses only through a pharmacist-verified prescription order of the consultation. The clinician (licensed prescriber) orders it and the pharmacist
     * verifies it, over HTTP, for the given tenant. Returns the order id.
     */
    String verifiedOrder(String tenant, String encounterId, String lotId, int qty) throws Exception {
        var created = json(send("POST", "/api/v1/orders-medication/prescription-orders", login(tenant, "clinician"), "{\"encounterId\":\"" + encounterId + "\",\"prescriberLicenceNumber\":\"LIC-E2E\",\"signatureRef\":\"SIG-E2E\","
                + "\"lines\":[{\"medicationId\":\"" + lotId + "\",\"medicationName\":\"E2E drug\",\"dosage\":\"1\",\"frequency\":\"BD\",\"durationDays\":3,\"quantity\":" + qty + ",\"instructions\":\"\"}]}", "rx-" + encounterId)
                .andExpect(status().isCreated()));
        sendIfMatch("POST", "/api/v1/orders-medication/prescription-orders/" + created.get("id").asString() + "/verification", login(tenant, "pharmacist"), null, null, created.get("version").asLong()).andExpect(status().isOk());
        return created.get("id").asString();
    }
}
