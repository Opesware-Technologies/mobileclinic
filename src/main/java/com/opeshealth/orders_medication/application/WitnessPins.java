package com.opeshealth.orders_medication.application;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** eMAR second-checker PINs (C-07): PBKDF2-HMAC-SHA256 with a per-PIN random salt, constant-time compare; one-time witness tokens are 256-bit random values. */
public final class WitnessPins {
    private WitnessPins() {}
    private static final SecureRandom RANDOM = new SecureRandom();
    static final int ITERATIONS = 210_000;   // OWASP Password Storage Cheat Sheet (2023) figure for PBKDF2-HMAC-SHA256

    public static String hash(String pin) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        return "pbkdf2-sha256$" + ITERATIONS + "$" + Base64.getEncoder().encodeToString(salt) + "$" + Base64.getEncoder().encodeToString(derive(pin, salt, ITERATIONS));
    }

    public static boolean matches(String pin, String stored) {
        if (pin == null || stored == null) return false;
        String[] p = stored.split("\\$");
        if (p.length != 4 || !"pbkdf2-sha256".equals(p[0])) return false;
        int it;
        try { it = Integer.parseInt(p[1]); } catch (NumberFormatException e) { return false; }
        return MessageDigest.isEqual(derive(pin, Base64.getDecoder().decode(p[2]), it), Base64.getDecoder().decode(p[3]));
    }

    public static String newToken() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static byte[] derive(String pin, byte[] salt, int iterations) {
        try {
            KeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, iterations, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (java.security.GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
}
