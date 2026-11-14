package com.opeshealth.platform.infrastructure.messaging;

import com.opeshealth.platform.application.WebhookPorts.SecretCipher;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** AES-256-GCM envelope for webhook signing secrets: {@code v1:} + base64(iv || ciphertext+tag). The key (32 bytes, base64) comes from configuration/Secret Manager, never the database. */
public class AesGcmSecretCipher implements SecretCipher {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SecretKeySpec key;

    public AesGcmSecretCipher(String base64Key) {
        byte[] k = Base64.getDecoder().decode(base64Key);
        if (k.length != 32) throw new IllegalArgumentException("webhook secret key must be 32 bytes (base64)");
        this.key = new SecretKeySpec(k, "AES");
    }

    @Override
    public String encrypt(String clear) {
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(clear.getBytes(StandardCharsets.UTF_8));
            byte[] all = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(ct, 0, all, iv.length, ct.length);
            return "v1:" + Base64.getEncoder().encodeToString(all);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("cannot encrypt webhook secret", e);
        }
    }

    @Override
    public String decrypt(String stored) {
        try {
            if (stored == null || !stored.startsWith("v1:")) throw new IllegalStateException("unknown secret format");
            byte[] all = Base64.getDecoder().decode(stored.substring(3));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, all, 0, 12));
            return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("cannot decrypt webhook secret", e);
        }
    }

    /** Used when no key is configured: webhooks are inert (creation fails loudly) rather than storing secrets in the clear. */
    public static SecretCipher unconfigured() {
        return new SecretCipher() {
            @Override public String encrypt(String clear) { throw new IllegalStateException("webhook secret key (opes.webhooks.secret-key) is not configured"); }
            @Override public String decrypt(String stored) { throw new IllegalStateException("webhook secret key (opes.webhooks.secret-key) is not configured"); }
        };
    }
}
