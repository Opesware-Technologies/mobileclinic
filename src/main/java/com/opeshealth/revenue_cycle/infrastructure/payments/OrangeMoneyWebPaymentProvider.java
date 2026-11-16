package com.opeshealth.revenue_cycle.infrastructure.payments;

import com.opeshealth.platform.application.SecretResolver;
import com.opeshealth.platform.infrastructure.provider.ProviderHttp;
import com.opeshealth.revenue_cycle.application.payments.PaymentProvider;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Orange Money Web Payment API adapter. Source: Orange Developer, "Orange Money WebPay" (developer.orange.com/apis/om-webpay):
 * <ul>
 *   <li>POST {oauthUrl} ({@code /oauth/v3/token}) with {@code Authorization: Basic <authorization header issued by Orange>}, form {@code grant_type=client_credentials}: {@code access_token}.</li>
 *   <li>POST {base}/orange-money-webpay/{country}/v1/webpayment with Bearer, JSON {merchant_key, currency, order_id, amount, return_url, cancel_url, notif_url, lang, reference}:
 *       201 {pay_token, payment_url, notif_token}. The customer completes the payment on {@code payment_url}.</li>
 *   <li>POST {base}/orange-money-webpay/{country}/v1/transactionstatus with JSON {order_id, amount, pay_token}: {status: INITIATED|PENDING|EXPIRED|SUCCESS|FAILED, txnid}.</li>
 *   <li>The notification POSTed to notif_url carries {status, notif_token, txnid}; the notif_token must equal the one returned at initiation.</li>
 * </ul>
 * Orange's sandbox currency is OUV; production uses the local currency (config). Credentials come from secret references.
 */
public class OrangeMoneyWebPaymentProvider implements PaymentProvider {
    public record Config(String baseUrl, String oauthUrl, String country, String authorizationHeaderRef, String merchantKeyRef, String returnUrl, String cancelUrl, String lang) {}

    private final Config cfg;
    private final SecretResolver secrets;
    private final ProviderHttp http;
    private final JsonMapper json = JsonMapper.builder().build();

    public OrangeMoneyWebPaymentProvider(Config cfg, SecretResolver secrets, ProviderHttp http) { this.cfg = cfg; this.secrets = secrets; this.http = http; }

    @Override public String name() { return "Orange Money"; }

    private JsonNode parse(String body) {
        try { return json.readTree(body); } catch (RuntimeException e) { throw new ProviderUnavailable("bad_json", e); }
    }

    private String token() {
        var r = http.send("POST", cfg.oauthUrl(), Map.of("Authorization", secrets.resolve(cfg.authorizationHeaderRef()), "Content-Type", "application/x-www-form-urlencoded", "Accept", "application/json"), "grant_type=client_credentials");
        if (!r.ok()) throw r.transientFailure() ? new ProviderUnavailable("token_http_" + r.status()) : new ProviderRejected("token_http_" + r.status());
        String t = parse(r.body()).path("access_token").asString("");
        if (t.isBlank()) throw new ProviderUnavailable("token_missing");
        return t;
    }

    private String url(String op) { return cfg.baseUrl() + "/orange-money-webpay/" + cfg.country() + "/v1/" + op; }

    private Map<String, String> headers() {
        return Map.of("Authorization", "Bearer " + token(), "Content-Type", "application/json", "Accept", "application/json");
    }

    /** Helper for callers that hold the consumer key and secret instead of the ready-made header. */
    public static String basicHeader(String consumerKey, String consumerSecret) {
        return "Basic " + Base64.getEncoder().encodeToString((consumerKey + ":" + consumerSecret).getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public Initiation requestToPay(CollectionRequest q) {
        try {
            var b = json.createObjectNode();
            b.put("merchant_key", secrets.resolve(cfg.merchantKeyRef()));
            b.put("currency", q.currency());
            b.put("order_id", q.referenceId());
            b.put("amount", q.amount());
            b.put("return_url", cfg.returnUrl());
            b.put("cancel_url", cfg.cancelUrl());
            b.put("notif_url", q.callbackUrl());
            b.put("lang", cfg.lang());
            b.put("reference", q.externalId());
            var r = http.send("POST", url("webpayment"), headers(), json.writeValueAsString(b));
            if (!r.ok()) throw r.transientFailure() ? new ProviderUnavailable("webpayment_http_" + r.status()) : new ProviderRejected("webpayment_http_" + r.status());
            JsonNode n = parse(r.body());
            String pay = n.path("pay_token").asString(""), notif = n.path("notif_token").asString(""), page = n.path("payment_url").asString("");
            if (pay.isBlank() || notif.isBlank()) throw new ProviderRejected("webpayment_incomplete_answer");
            return new Initiation(pay, notif, page.isBlank() ? null : page);
        } catch (ProviderHttp.Unreachable e) {
            throw new ProviderUnavailable("unreachable", e);
        }
    }

    @Override
    public StatusResult status(Lookup l) {
        try {
            var b = json.createObjectNode();
            b.put("order_id", l.referenceId());
            b.put("amount", l.amount());
            b.put("pay_token", l.providerToken());
            var r = http.send("POST", url("transactionstatus"), headers(), json.writeValueAsString(b));
            if (!r.ok()) throw r.transientFailure() ? new ProviderUnavailable("status_http_" + r.status()) : new ProviderRejected("status_http_" + r.status());
            JsonNode n = parse(r.body());
            return switch (n.path("status").asString("")) {
                case "SUCCESS" -> {
                    String tx = n.path("txnid").asString("");
                    if (tx.isBlank()) throw new ProviderUnavailable("success_without_txnid");
                    yield new StatusResult(State.SUCCESSFUL, tx, null);
                }
                case "FAILED" -> new StatusResult(State.FAILED, null, "failed");
                case "EXPIRED" -> new StatusResult(State.EXPIRED, null, "expired");
                case "INITIATED", "PENDING" -> new StatusResult(State.PENDING, null, null);
                default -> throw new ProviderUnavailable("unknown_status");
            };
        } catch (ProviderHttp.Unreachable e) {
            throw new ProviderUnavailable("unreachable", e);
        }
    }
}
