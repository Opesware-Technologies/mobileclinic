package com.opeshealth.patient_engagement.infrastructure.providers;

import com.opeshealth.patient_engagement.application.MessageProvider;
import com.opeshealth.patient_engagement.domain.Delivery.*;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import com.opeshealth.platform.application.SecretResolver;
import com.opeshealth.platform.infrastructure.provider.ProviderHttp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * WhatsApp Business Cloud API adapter. Source: Meta, WhatsApp Business Platform Cloud API (developers.facebook.com/docs/whatsapp/cloud-api/guides/send-messages and
 * /docs/whatsapp/cloud-api/webhooks/components):
 * <ul>
 *   <li>POST {graph}/{version}/{phone-number-id}/messages, {@code Authorization: Bearer <access token>}, JSON {messaging_product:"whatsapp", recipient_type:"individual", to, type:"text", text:{body}};
 *       answer {messages:[{id:"wamid..."}]}. NOTE: a free-form text message is only deliverable inside the 24 h customer-service window; outside it Meta requires an approved template
 *       (this adapter does not map internal template codes to Meta templates: a rejected send surfaces as a permanent failure).</li>
 *   <li>Webhook POST: {entry[].changes[].value.statuses[]{id, status: sent|delivered|read|failed, timestamp, errors[]{code}}}, signed with {@code X-Hub-Signature-256: sha256=HMAC(app secret, raw body)};
 *       GET verification handshake {@code hub.mode=subscribe&hub.verify_token&hub.challenge}.</li>
 * </ul>
 * 'read' is folded into delivered (it implies delivery). Tokens come from secret references.
 */
public class WhatsAppCloudProvider implements MessageProvider {
    public record Config(String graphBaseUrl, String apiVersion, String phoneNumberIdRef, String accessTokenRef) {}

    private final Config cfg;
    private final SecretResolver secrets;
    private final ProviderHttp http;
    private final JsonMapper json = JsonMapper.builder().build();

    public WhatsAppCloudProvider(Config cfg, SecretResolver secrets, ProviderHttp http) { this.cfg = cfg; this.secrets = secrets; this.http = http; }

    @Override public Channel channel() { return Channel.WHATSAPP; }

    @Override
    public Outcome send(Request req) {
        var b = json.createObjectNode();
        b.put("messaging_product", "whatsapp");
        b.put("recipient_type", "individual");
        b.put("to", req.phone().replaceAll("[^0-9]", ""));
        b.put("type", "text");
        b.putObject("text").put("body", req.message());
        ProviderHttp.Response r;
        try {
            r = http.send("POST", cfg.graphBaseUrl() + "/" + cfg.apiVersion() + "/" + secrets.resolve(cfg.phoneNumberIdRef()) + "/messages",
                    Map.of("Authorization", "Bearer " + secrets.resolve(cfg.accessTokenRef()), "Content-Type", "application/json"), json.writeValueAsString(b));
        } catch (ProviderHttp.Unreachable e) { return new Transient("unreachable"); }
        if (r.transientFailure()) return new Transient("http_" + r.status());
        if (!r.ok()) {
            String code = "http_" + r.status();
            try { JsonNode c = json.readTree(r.body()).path("error").path("code"); if (c.isNumber()) code += "_code_" + c.asInt(); } catch (RuntimeException ignored) { }
            return new Permanent(code);
        }
        try {
            String id = json.readTree(r.body()).path("messages").path(0).path("id").asString("");
            return id.isBlank() ? new Permanent("no_message_id") : new Accepted(id);
        } catch (RuntimeException e) { return new Transient("bad_response"); }
    }

    public static List<Receipt> parseStatuses(String rawBody) {
        List<Receipt> out = new ArrayList<>();
        JsonNode root = JsonMapper.builder().build().readTree(rawBody);
        for (JsonNode entry : root.path("entry")) for (JsonNode ch : entry.path("changes")) for (JsonNode s : ch.path("value").path("statuses")) {
            String id = s.path("id").asString(""), st = s.path("status").asString("");
            if (id.isBlank()) continue;
            String ev = id + "|" + st + "|" + s.path("timestamp").asString("");
            switch (st) {
                case "sent" -> out.add(new Receipt(id, ReceiptStatus.SENT, ev, null));
                case "delivered", "read" -> out.add(new Receipt(id, ReceiptStatus.DELIVERED, ev, null));
                case "failed" -> out.add(new Receipt(id, ReceiptStatus.FAILED, ev, "code_" + s.path("errors").path(0).path("code").asInt(0)));
                default -> { }
            }
        }
        return out;
    }
}
