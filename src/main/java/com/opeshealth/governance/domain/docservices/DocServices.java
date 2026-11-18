package com.opeshealth.governance.domain.docservices;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Module 93 pure rules (verification required, from memory): SHA-256 digest per NIST FIPS 180-4; the verification code is carried in a QR Code (ISO/IEC 18004:2015) drawn by the client.
 * Rendering substitutes {{name}} placeholders with clinic-supplied values; a missing value is an error, never a blank.
 */
public final class DocServices {
    private DocServices() {}
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([a-zA-Z][a-zA-Z0-9_]{0,59})\\s*}}");
    private static final char[] BASE32 = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();   // no 0/O/1/I
    private static final SecureRandom RANDOM = new SecureRandom();

    public enum Status { ISSUED, REVOKED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    public enum Outcome { VALID, REVOKED, NOT_FOUND, MISMATCH;
        public String db() { return name().toLowerCase(Locale.ROOT); }
    }

    public record Issued(String id, String facilityId, String kind, String templateRef, String renderedText, String contentSha256, String verificationCode, Status status, String issuedBy, Instant issuedAt,
                         String revokedBy, Instant revokedAt, String revocationReason, long version) {}

    public record Verification(Outcome outcome, String documentId, String kind, Instant issuedAt) {}

    /** @throws IllegalArgumentException naming the first placeholder with no value */
    public static String render(String template, Map<String, String> values) {
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String v = values.get(m.group(1));
            if (v == null) throw new IllegalArgumentException("no value for placeholder " + m.group(1));
            m.appendReplacement(out, Matcher.quoteReplacement(v));
        }
        m.appendTail(out);
        return out.toString();
    }

    public static String sha256(String text) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** 128 random bits as 26 characters of a confusion-free base32 alphabet. */
    public static String newCode() {
        StringBuilder b = new StringBuilder(26);
        for (int i = 0; i < 26; i++) b.append(BASE32[RANDOM.nextInt(32)]);
        return b.toString();
    }
}
