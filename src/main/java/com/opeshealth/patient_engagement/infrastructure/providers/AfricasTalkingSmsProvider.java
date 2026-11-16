package com.opeshealth.patient_engagement.infrastructure.providers;

import com.opeshealth.patient_engagement.application.MessageProvider;
import com.opeshealth.patient_engagement.domain.Delivery.*;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import com.opeshealth.platform.application.SecretResolver;
import com.opeshealth.platform.infrastructure.provider.ProviderHttp;
import com.opeshealth.platform.infrastructure.provider.WebhookSignatures;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * SMS adapter for an Africa's Talking-style HTTP gateway. Source: Africa's Talking SMS API (developers.africastalking.com/docs/sms/sending/bulk, /docs/sms/notifications):
 * <ul>
 *   <li>POST {base}/version1/messaging, headers {@code apiKey}, {@code Accept: application/json}, form {username, to, message, from?}; answer 201 with
 *       {@code SMSMessageData.Recipients[]{statusCode, number, status, cost, messageId}}. statusCode 100 Processed, 101 Sent, 102 Queued mean accepted.</li>
 *   <li>Delivery report: form POST {id, status (Success|Sent|Submitted|Buffered|Rejected|Failed), phoneNumber, networkCode, failureReason}; only {@code Success} is delivery.
 *       The gateway signs nothing, so the receiver authenticates the callback with a URL capability token ({@link WebhookSignatures#urlToken}).</li>
 * </ul>
 * The api key and username are secret references. The phone number and message never reach a log or an error code.
 */
public class AfricasTalkingSmsProvider implements MessageProvider {
    public record Config(String baseUrl, String usernameRef, String apiKeyRef, String senderId) {}

    private final Config cfg;
    private final SecretResolver secrets;
    private final ProviderHttp http;
    private final JsonMapper json = JsonMapper.builder().build();

    public AfricasTalkingSmsProvider(Config cfg, SecretResolver secrets, ProviderHttp http) { this.cfg = cfg; this.secrets = secrets; this.http = http; }

    @Override public Channel channel() { return Channel.SMS; }

    @Override
    public Outcome send(Request req) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("username", secrets.resolve(cfg.usernameRef()));
        form.put("to", req.phone());
        form.put("message", req.message());
        if (cfg.senderId() != null && !cfg.senderId().isBlank()) form.put("from", cfg.senderId());
        StringBuilder body = new StringBuilder();
        form.forEach((k, v) -> { if (body.length() > 0) body.append('&'); body.append(URLEncoder.encode(k, StandardCharsets.UTF_8)).append('=').append(URLEncoder.encode(v, StandardCharsets.UTF_8)); });
        ProviderHttp.Response r;
        try {
            r = http.send("POST", cfg.baseUrl() + "/version1/messaging", Map.of("apiKey", secrets.resolve(cfg.apiKeyRef()), "Accept", "application/json", "Content-Type", "application/x-www-form-urlencoded"), body.toString());
        } catch (ProviderHttp.Unreachable e) { return new Transient("unreachable"); }
        if (r.transientFailure()) return new Transient("http_" + r.status());
        if (!r.ok()) return new Permanent("http_" + r.status());
        try {
            JsonNode rec = json.readTree(r.body()).path("SMSMessageData").path("Recipients");
            if (!rec.isArray() || rec.isEmpty()) return new Permanent("no_recipient_result");
            JsonNode first = rec.get(0);
            int code = first.path("statusCode").asInt(0);
            String id = first.path("messageId").asString("");
            if ((code == 100 || code == 101 || code == 102) && !id.isBlank()) return new Accepted(id);
            return code == 0 || code >= 500 ? new Transient("provider_status_" + code) : new Permanent("provider_status_" + code);   // 4xx-style per-recipient codes (invalid number, blacklisted) never succeed on retry
        } catch (RuntimeException e) { return new Transient("bad_response"); }
    }

    /** Parses one delivery-report form body. Returns empty for non-final progress ({@code Sent, Submitted, Buffered}) other than as SENT. */
    public static List<Receipt> parseReport(String formBody) {
        Map<String, String> f = new LinkedHashMap<>();
        for (String kv : formBody.split("&")) {
            int i = kv.indexOf('=');
            if (i > 0) f.put(URLDecoder.decode(kv.substring(0, i), StandardCharsets.UTF_8), URLDecoder.decode(kv.substring(i + 1), StandardCharsets.UTF_8));
        }
        String id = f.get("id"), st = f.get("status");
        List<Receipt> out = new ArrayList<>();
        if (id == null || id.isBlank() || st == null) return out;
        String ev = id + "|" + st.toLowerCase();
        switch (st.toLowerCase()) {
            case "success" -> out.add(new Receipt(id, ReceiptStatus.DELIVERED, ev, null));
            case "failed", "rejected" -> out.add(new Receipt(id, ReceiptStatus.FAILED, ev, f.getOrDefault("failureReason", "failed").replaceAll("[^A-Za-z0-9_ -]", "").trim()));
            case "sent", "submitted", "buffered" -> out.add(new Receipt(id, ReceiptStatus.SENT, ev, null));
            default -> { }
        }
        return out;
    }
}
