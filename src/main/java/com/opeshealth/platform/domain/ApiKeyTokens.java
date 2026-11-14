package com.opeshealth.platform.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * API key material. Format {@code opk_<prefix>_<secret>}: the 10-character prefix is a non-secret lookup handle, the secret is
 * 256 random bits. Only SHA-256(secret) is stored (the secret has full entropy, so a fast hash is appropriate and a
 * database leak does not reveal keys). The full key is shown once at creation and never logged.
 */
public final class ApiKeyTokens {
    public static final String SCHEME = "ApiKey";
    private static final Pattern FORMAT = Pattern.compile("^opk_([a-z0-9]{10})_([A-Za-z0-9_-]{43})$");
    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    /** Hash compared against when the prefix is unknown, so that the unknown-key path costs the same. */
    public static final String DUMMY_HASH = "0".repeat(64);

    private ApiKeyTokens() {}

    /** Parsed key: prefix is public, secret must be handled as a credential. toString never prints either. */
    public record Parsed(String prefix, String secret) {
        @Override public String toString() { return "Parsed[redacted]"; }
    }

    /** A freshly generated key; {@code token} is the only copy of the secret. */
    public record Generated(String prefix, String token, String secretHash) {
        @Override public String toString() { return "Generated[prefix=" + prefix + ", redacted]"; }
    }

    public static Generated generate() {
        StringBuilder p = new StringBuilder(10);
        for (int i = 0; i < 10; i++) p.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        byte[] s = new byte[32];
        RANDOM.nextBytes(s);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(s);
        return new Generated(p.toString(), "opk_" + p + "_" + secret, hash(secret));
    }

    public static Optional<Parsed> parse(String token) {
        if (token == null || token.length() > 80) return Optional.empty();
        Matcher m = FORMAT.matcher(token);
        return m.matches() ? Optional.of(new Parsed(m.group(1), m.group(2))) : Optional.empty();
    }

    public static String hash(String secret) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Constant-time comparison of the hash of the presented secret with the stored hash (a dummy when none is stored). */
    public static boolean matches(String presentedSecret, String storedHash) {
        byte[] a = hash(presentedSecret).getBytes(StandardCharsets.US_ASCII);
        byte[] b = (storedHash == null ? DUMMY_HASH : storedHash).getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(a, b);
    }
}
