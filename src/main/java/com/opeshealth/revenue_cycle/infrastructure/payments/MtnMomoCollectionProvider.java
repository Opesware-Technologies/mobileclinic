package com.opeshealth.revenue_cycle.infrastructure.payments;

import com.opeshealth.platform.application.SecretResolver;
import com.opeshealth.platform.infrastructure.provider.ProviderHttp;
import com.opeshealth.revenue_cycle.application.payments.PaymentProvider;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * MTN MoMo Collection API adapter. Source: MTN MoMo Developer Portal, "Collection" API (momodeveloper.mtn.com/API-collections#api=collection):
 * <ul>
 *   <li>POST {base}/collection/token/ with {@code Authorization: Basic base64(apiUser:apiKey)} and {@code Ocp-Apim-Subscription-Key}: returns {@code access_token}.</li>
 *   <li>POST {base}/collection/v1_0/requesttopay with {@code Authorization: Bearer}, {@code X-Reference-Id} (UUID), {@code X-Target-Environment}, optional {@code X-Callback-Url},
 *       body {amount, currency, externalId, payer{partyIdType=MSISDN, partyId}, payerMessage, payeeNote}: 202 Accepted.</li>
 *   <li>GET {base}/collection/v1_0/requesttopay/{referenceId}: {status: PENDING|SUCCESSFUL|FAILED, financialTransactionId, reason}.</li>
 * </ul>
 * MTN signs no callback; the callback is only a hint to call {@link #status}. The sandbox accepts EUR only, production uses the local currency (config).
 * Credentials come from secret references, resolved per call.
 */
public class MtnMomoCollectionProvider implements PaymentProvider {
    public record Config(String baseUrl, String targetEnvironment, String subscriptionKeyRef, String apiUserRef, String apiKeyRef) {}

    private final Config cfg;
    private final SecretResolver secrets;
    private final ProviderHttp http;
    private final JsonMapper json = JsonMapper.builder().build();

    public MtnMomoCollectionProvider(Config cfg, SecretResolver secrets, ProviderHttp http) { this.cfg = cfg; this.secrets = secrets; this.http = http; }

    @Override public String name() { return "MTN MoMo"; }

    private String token() {
        String basic = Base64.getEncoder().encodeToString((secrets.resolve(cfg.apiUserRef()) + ":" + secrets.resolve(cfg.apiKeyRef())).getBytes(StandardCharsets.UTF_8));
        var r = http.send("POST", cfg.baseUrl() + "/collection/token/", Map.of("Authorization", "Basic " + basic, "Ocp-Apim-Subscription-Key", secrets.resolve(cfg.subscriptionKeyRef())), "");
        if (!r.ok()) throw r.transientFailure() ? new ProviderUnavailable("token_http_" + r.status()) : new ProviderRejected("token_http_" + r.status());
        String t = parse(r.body()).path("access_token").asString("");
        if (t.isBlank()) throw new ProviderUnavailable("token_missing");
        return t;
    }

    private JsonNode parse(String body) {
        try { return json.readTree(body); } catch (RuntimeException e) { throw new ProviderUnavailable("bad_json", e); }
    }

    private Map<String, String> headers(String bearer, String referenceId, String callbackUrl) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + bearer);
        h.put("X-Target-Environment", cfg.targetEnvironment());
        h.put("Ocp-Apim-Subscription-Key", secrets.resolve(cfg.subscriptionKeyRef()));
        if (referenceId != null) h.put("X-Reference-Id", referenceId);
        if (callbackUrl != null && !callbackUrl.isBlank()) h.put("X-Callback-Url", callbackUrl);
        h.put("Content-Type", "application/json");
        return h;
    }

    @Override
    public Initiation requestToPay(CollectionRequest q) {
        try {
            var body = json.createObjectNode();
            body.put("amount", Long.toString(q.amount()));
            body.put("currency", q.currency());
            body.put("externalId", q.externalId());
            body.putObject("payer").put("partyIdType", "MSISDN").put("partyId", q.payerMsisdn());
            body.put("payerMessage", q.payerMessage() == null ? "" : q.payerMessage());
            body.put("payeeNote", q.payeeNote() == null ? "" : q.payeeNote());
            var r = http.send("POST", cfg.baseUrl() + "/collection/v1_0/requesttopay", headers(token(), q.referenceId(), q.callbackUrl()), json.writeValueAsString(body));
            if (r.status() == 202) return new Initiation(null, null, null);
            throw r.transientFailure() ? new ProviderUnavailable("requesttopay_http_" + r.status()) : new ProviderRejected("requesttopay_http_" + r.status());
        } catch (ProviderHttp.Unreachable e) {
            throw new ProviderUnavailable("unreachable", e);
        }
    }

    @Override
    public StatusResult status(Lookup l) {
        try {
            var r = http.send("GET", cfg.baseUrl() + "/collection/v1_0/requesttopay/" + l.referenceId(), headers(token(), null, null), null);
            if (r.status() == 404) throw new ProviderRejected("unknown_reference");
            if (!r.ok()) throw r.transientFailure() ? new ProviderUnavailable("status_http_" + r.status()) : new ProviderRejected("status_http_" + r.status());
            JsonNode n = parse(r.body());
            String reason = n.path("reason").isObject() ? n.path("reason").path("code").asString("") : n.path("reason").asString("");
            return switch (n.path("status").asString("")) {
                case "SUCCESSFUL" -> {
                    String tx = n.path("financialTransactionId").asString("");
                    if (tx.isBlank()) throw new ProviderUnavailable("successful_without_transaction_id");   // never confirm without the provider's own id
                    yield new StatusResult(State.SUCCESSFUL, tx, null);
                }
                case "FAILED" -> new StatusResult(State.FAILED, null, reason.isBlank() ? "failed" : reason);
                case "PENDING" -> new StatusResult(State.PENDING, null, null);
                default -> throw new ProviderUnavailable("unknown_status");   // unknown = not confirmed
            };
        } catch (ProviderHttp.Unreachable e) {
            throw new ProviderUnavailable("unreachable", e);
        }
    }
}
