package com.opeshealth.research_ctms.domain;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Deterministic HMAC-SHA256 pseudonyms keyed by a per-study salt. Parity with Express generatePseudonymToken. */
public final class StudyPseudonymizer {
    private StudyPseudonymizer() {}

    public static String hmacHexUpper(String salt, String message) {
        if (salt == null || salt.isBlank()) throw new IllegalArgumentException("study salt is required");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(salt.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().withUpperCase().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static String token(String prefix, String rawIdentifier, String salt) {
        return prefix + "-" + hmacHexUpper(salt, prefix + "::" + rawIdentifier);
    }
}
