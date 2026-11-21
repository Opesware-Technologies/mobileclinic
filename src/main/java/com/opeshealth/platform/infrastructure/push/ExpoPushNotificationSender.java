package com.opeshealth.platform.infrastructure.push;

import com.opeshealth.platform.application.push.PushNotificationSender;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Expo push adapter (https://exp.host/--/api/v2/push/send). Enabled only by {@code opes.push.expo.enabled=true}. Payload: generic title/body from
 * {@link PushNotificationSender#text} plus {@code data.key}; never PHI. At most 100 messages per request (Expo limit). Retries 429/5xx/IO errors with
 * exponential backoff (bounded attempts); tickets with {@code details.error = DeviceNotRegistered} are returned as invalid tokens for removal. Push
 * receipts (second-stage delivery check) are not polled yet. Logs never contain tokens.
 */
public class ExpoPushNotificationSender implements PushNotificationSender {
    public static final String URL = "https://exp.host/--/api/v2/push/send";
    private static final Logger LOG = LoggerFactory.getLogger(ExpoPushNotificationSender.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** HTTP seam (tests replace it). */
    public interface Transport { Response post(String json) throws IOException; }
    public record Response(int status, String body) {}

    public interface Sleeper { void sleep(long millis) throws InterruptedException; }

    private final Transport transport;
    private final int maxAttempts;
    private final long baseBackoffMillis;
    private final Sleeper sleeper;

    public ExpoPushNotificationSender(Transport transport, int maxAttempts, long baseBackoffMillis, Sleeper sleeper) {
        this.transport = transport; this.maxAttempts = Math.max(1, maxAttempts); this.baseBackoffMillis = Math.max(0, baseBackoffMillis); this.sleeper = sleeper;
    }

    /** Default HTTP transport; the optional access token (enhanced push security) is sent as a bearer header. */
    public static Transport http(String accessToken) {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        return json -> {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(URL)).timeout(Duration.ofSeconds(15)).header("Content-Type", "application/json").header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json));
            if (accessToken != null && !accessToken.isBlank()) b.header("Authorization", "Bearer " + accessToken);
            try {
                HttpResponse<String> r = client.send(b.build(), HttpResponse.BodyHandlers.ofString());
                return new Response(r.statusCode(), r.body());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted", e);
            }
        };
    }

    @Override
    public Outcome send(String tenantId, List<String> pushTokens, String messageKey) {
        if (pushTokens == null || pushTokens.isEmpty()) return Outcome.of(Result.NOT_CONFIGURED);
        List<String> tokens = List.copyOf(new LinkedHashSet<>(pushTokens));
        Set<String> invalid = new LinkedHashSet<>();
        boolean anySent = false, anyFailed = false;
        for (int i = 0; i < tokens.size(); i += 100) {
            List<String> chunk = tokens.subList(i, Math.min(tokens.size(), i + 100));
            ArrayNode messages = JSON.createArrayNode();
            for (String t : chunk) {
                ObjectNode m = messages.addObject();
                m.put("to", t);
                m.put("title", "Medicabria");
                m.put("body", PushNotificationSender.text(messageKey));
                m.put("sound", "default");   // iOS: the default sound; the OS Do Not Disturb / Focus still applies (never critical / time-sensitive)
                m.put("channelId", PushNotificationSender.channel(messageKey));   // Android: "shifts" (sound, high importance) for roster keys
                m.put("priority", "high");
                // secure messaging: urgent / STAT use their own Android channel (distinct sound configured by the app); iOS time-sensitive
                if ("message.stat".equals(messageKey) || "message.urgent".equals(messageKey)) { m.put("channelId", messageKey.substring(8)); m.put("interruptionLevel", "time-sensitive"); }
                else if (messageKey != null && messageKey.startsWith("message.")) m.put("channelId", "messages");
                m.putObject("data").put("key", messageKey);
            }
            Response r = postWithRetry(messages.toString());
            if (r == null || r.status() / 100 != 2) { anyFailed = true; continue; }
            try {
                JsonNode data = JSON.readTree(r.body()).path("data");
                for (int k = 0; k < chunk.size() && k < data.size(); k++) {
                    JsonNode ticket = data.get(k);
                    if ("ok".equals(ticket.path("status").asString(""))) anySent = true;
                    else if ("DeviceNotRegistered".equals(ticket.path("details").path("error").asString(""))) invalid.add(chunk.get(k));
                    else anyFailed = true;
                }
            } catch (RuntimeException e) {
                anyFailed = true;
            }
        }
        Result res = anySent ? Result.SENT : anyFailed ? Result.FAILED : Result.SENT;
        return new Outcome(res, new ArrayList<>(invalid));
    }

    private Response postWithRetry(String json) {
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                Response r = transport.post(json);
                if (r.status() != 429 && r.status() < 500) return r;
                LOG.warn("Expo push returned HTTP {} (attempt {}/{})", r.status(), attempt, maxAttempts);
                if (attempt == maxAttempts) return r;
            } catch (IOException e) {
                LOG.warn("Expo push request failed (attempt {}/{}): {}", attempt, maxAttempts, e.getClass().getSimpleName());
                if (attempt == maxAttempts) return null;
            }
            try { sleeper.sleep(baseBackoffMillis * (1L << (attempt - 1))); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return null; }
        }
        return null;
    }
}
