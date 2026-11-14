package com.opeshealth.platform.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.HexFormat;

/**
 * Webhook signature scheme: header {@code Opes-Signature: t=<unix seconds>,v1=<hex HMAC-SHA256(secret, t + "." + body)>}.
 * The timestamp is inside the signed content so a captured request cannot be replayed outside the tolerance window.
 */
public final class WebhookSignature {
    public static final String HEADER = "Opes-Signature";
    public static final Duration DEFAULT_TOLERANCE = Duration.ofMinutes(5);

    private WebhookSignature() {}

    public static String hmacHex(String secret, long timestampSeconds, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((timestampSeconds + "." + body).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String header(String secret, Instant at, String body) {
        long t = at.getEpochSecond();
        return "t=" + t + ",v1=" + hmacHex(secret, t, body);
    }

    /** Receiver-side check (also the reference for partners): valid signature AND timestamp within {@code tolerance} of {@code now}. */
    public static boolean verify(String secret, String headerValue, String body, Instant now, Duration tolerance) {
        if (headerValue == null || secret == null || body == null) return false;
        Long t = null;
        String v1 = null;
        for (String part : headerValue.split(",")) {
            String p = part.trim();
            if (p.startsWith("t=")) {
                try { t = Long.parseLong(p.substring(2)); } catch (NumberFormatException e) { return false; }
            } else if (p.startsWith("v1=")) {
                v1 = p.substring(3);
            }
        }
        if (t == null || v1 == null) return false;
        if (Math.abs(now.getEpochSecond() - t) > tolerance.toSeconds()) return false;
        byte[] expected = hmacHex(secret, t, body).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, v1.getBytes(StandardCharsets.UTF_8));
    }
}
