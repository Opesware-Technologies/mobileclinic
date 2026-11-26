package com.opeshealth.patient_access.application.mobile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Compact signed NFC health ID token: {@code v1.<healthIdRef>.<keyId>.<sig>}. healthIdRef = 128 random bits (base64url, 22 chars), keyId = signing key
 * id, sig = HMAC-SHA256("v1." + healthIdRef + "." + keyId) truncated to 16 bytes, base64url. No PHI. The key ring holds the active key
 * ({@code OPES_NFC_TAG_KEY}, 32+ bytes) and optional retired keys still accepted on resolve (rotation). Verification is constant time.
 */
public final class HealthIdTagCodec {
    public static final String EXTERNAL_TYPE = "opeshealth.net:hid";
    public static final int MIN_SECRET_BYTES = 32;
    private static final Pattern TOKEN = Pattern.compile("^v1\\.([A-Za-z0-9_-]{22})\\.([a-z0-9]{1,16})\\.([A-Za-z0-9_-]{22})$");
    private static final Pattern KEY_ID = Pattern.compile("^[a-z0-9]{1,16}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String activeKeyId;
    private final Map<String, byte[]> keys;

    private HealthIdTagCodec(String activeKeyId, Map<String, byte[]> keys) { this.activeKeyId = activeKeyId; this.keys = keys; }

    /** Not configured: issue and resolve answer "not configured". */
    public static HealthIdTagCodec unconfigured() { return new HealthIdTagCodec(null, Map.of()); }

    /**
     * @param activeKeyId id of the signing key (e.g. k1)
     * @param activeSecret the signing key, 32+ bytes (blank = unconfigured)
     * @param retired comma-separated {@code keyId:secret} pairs still accepted on resolve (may be blank)
     */
    public static HealthIdTagCodec of(String activeKeyId, String activeSecret, String retired) {
        if (activeSecret == null || activeSecret.isBlank()) return unconfigured();
        Map<String, byte[]> k = new LinkedHashMap<>();
        k.put(checkKeyId(activeKeyId), checkSecret(activeSecret));
        if (retired != null && !retired.isBlank()) {
            for (String pair : retired.split(",")) {
                String p = pair.trim();
                if (p.isEmpty()) continue;
                int i = p.indexOf(':');
                if (i <= 0) throw new IllegalArgumentException("opes.nfc.retired-keys entries must be keyId:secret");
                String id = checkKeyId(p.substring(0, i));
                if (k.containsKey(id)) throw new IllegalArgumentException("duplicate NFC key id " + id);
                k.put(id, checkSecret(p.substring(i + 1)));
            }
        }
        return new HealthIdTagCodec(activeKeyId, Map.copyOf(k));
    }

    private static String checkKeyId(String id) {
        if (id == null || !KEY_ID.matcher(id).matches()) throw new IllegalArgumentException("NFC key id must match [a-z0-9]{1,16}");
        return id;
    }

    private static byte[] checkSecret(String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        if (b.length < MIN_SECRET_BYTES) throw new IllegalArgumentException("NFC tag key must be at least " + MIN_SECRET_BYTES + " bytes");
        return b;
    }

    public boolean configured() { return activeKeyId != null; }
    public String activeKeyId() { return activeKeyId; }
    public boolean knows(String keyId) { return keys.containsKey(keyId); }

    public static String newHealthIdRef() {
        byte[] b = new byte[16];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** Token for a stored reference, signed with the named key (the active one for new tags). */
    public String token(String healthIdRef, String keyId) {
        byte[] key = keys.get(keyId);
        if (key == null) throw new IllegalStateException("NFC key " + keyId + " is not in the key ring");
        return "v1." + healthIdRef + "." + keyId + "." + sig(key, healthIdRef, keyId);
    }

    /** The verified healthIdRef and key id, or empty for anything malformed, signed with an unknown key or with a wrong signature. */
    public Optional<String[]> verify(String token) {
        if (token == null || token.length() > 80) return Optional.empty();
        var m = TOKEN.matcher(token);
        if (!m.matches()) return Optional.empty();
        byte[] key = keys.get(m.group(2));
        if (key == null) return Optional.empty();
        byte[] want = sig(key, m.group(1), m.group(2)).getBytes(StandardCharsets.US_ASCII);
        byte[] got = m.group(3).getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(want, got) ? Optional.of(new String[] {m.group(1), m.group(2)}) : Optional.empty();
    }

    /**
     * The token inside a scanned payload: the bare token, an NDEF URI {@code https://<host>/h/<token>} or the external-record text. Anything else yields
     * empty (the caller answers 404 without an oracle).
     */
    public static Optional<String> extractToken(String scanned) {
        if (scanned == null) return Optional.empty();
        String s = scanned.trim();
        if (s.length() > 300) return Optional.empty();
        if (s.startsWith("https://")) {
            int i = s.indexOf("/h/", "https://".length());
            if (i < 0) return Optional.empty();
            s = s.substring(i + 3);
            int q = s.indexOf('?');
            if (q >= 0) s = s.substring(0, q);
            if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        }
        return TOKEN.matcher(s).matches() ? Optional.of(s) : Optional.empty();
    }

    private static String sig(byte[] key, String ref, String keyId) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            byte[] full = mac.doFinal(("v1." + ref + "." + keyId).getBytes(StandardCharsets.US_ASCII));
            byte[] cut = new byte[16];
            System.arraycopy(full, 0, cut, 0, 16);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(cut);
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
