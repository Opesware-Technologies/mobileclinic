package com.opeshealth.platform.application;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * HMAC-SHA256 helpers for inbound provider webhooks.
 * <ul>
 *   <li>Meta WhatsApp Business Cloud API: {@code X-Hub-Signature-256: sha256=<hex HMAC-SHA256(app secret, raw body)>} (developers.facebook.com/docs/graph-api/webhooks/getting-started#event-notifications).</li>
 *   <li>Timestamped form {@code HMAC-SHA256(secret, timestamp + "." + subject + "." + body)} (subject = the callback's tenant/resource identity, so a captured signature
 *       cannot be replayed against another tenant or resource) for a signing relay in front of providers that do not sign (MTN MoMo and Africa's Talking publish no callback signature).</li>
 *   <li>Capability token: {@code HMAC-SHA256(secret, subject)} placed in the callback URL registered with the provider.</li>
 * </ul>
 * All comparisons are constant time. Nothing here logs a secret, a signature or a body.
 */
public final class WebhookSignatures {
    private WebhookSignatures() {}

    private static final HexFormat HEX = HexFormat.of();

    public static String hmacHex(String secret, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HEX.formatHex(mac.doFinal(data));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    /** Meta style: header value {@code sha256=<hex>} over the raw body. */
    public static boolean verifyMetaSha256(String appSecret, String headerValue, byte[] rawBody) {
        if (appSecret == null || appSecret.isBlank() || headerValue == null || !headerValue.startsWith("sha256=")) return false;
        return constantTimeEquals(hmacHex(appSecret, rawBody), headerValue.substring("sha256=".length()).toLowerCase());
    }

    public static String signTimestamped(String secret, long epochSeconds, String subject, String body) {
        return hmacHex(secret, (epochSeconds + "." + subject + "." + body).getBytes(StandardCharsets.UTF_8));
    }

    /** Relay style: signature over {@code timestamp.subject.body}; refuses a timestamp outside {@code tolerance} of {@code now} (replay window) in either direction. */
    public static boolean verifyTimestamped(String secret, String subject, String timestampHeader, String signatureHeader, String body, Instant now, Duration tolerance) {
        if (secret == null || secret.isBlank() || subject == null || timestampHeader == null || signatureHeader == null) return false;
        long ts;
        try { ts = Long.parseLong(timestampHeader.trim()); } catch (NumberFormatException e) { return false; }
        if (Math.abs(now.getEpochSecond() - ts) > tolerance.toSeconds()) return false;
        return constantTimeEquals(signTimestamped(secret, ts, subject, body), signatureHeader.trim().toLowerCase());
    }

    /** URL capability token for a callback registered with a provider that cannot sign. */
    public static String urlToken(String secret, String subject) { return hmacHex(secret, subject.getBytes(StandardCharsets.UTF_8)); }

    public static boolean verifyUrlToken(String secret, String subject, String token) {
        if (secret == null || secret.isBlank() || subject == null || token == null) return false;
        return constantTimeEquals(urlToken(secret, subject), token.toLowerCase());
    }

    public static String sha256Hex(String s) {
        try { return HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
}
