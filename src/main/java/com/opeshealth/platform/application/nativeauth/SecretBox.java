package com.opeshealth.platform.application.nativeauth;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** AES-256-GCM for secrets at rest (TOTP seeds) and in memory (a password held for the length of a 2FA step). Output = 12-byte nonce || ciphertext+tag. */
public final class SecretBox {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SecretKeySpec key;

    public SecretBox(byte[] key) {
        if (key == null || key.length != 32) throw new IllegalStateException("the native-auth secret key must be 32 bytes (base64 of 32 random bytes)");
        this.key = new SecretKeySpec(key.clone(), "AES");
    }

    /** HMAC-SHA256 under a key derived from this box's key (never the encryption key itself): non-reversible fingerprints for logs and counters. */
    public byte[] mac(String purpose, byte[] data) {
        try {
            Mac kdf = Mac.getInstance("HmacSHA256");
            kdf.init(new SecretKeySpec(key.getEncoded(), "HmacSHA256"));
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(kdf.doFinal(("opes-native-auth-mac|" + purpose).getBytes(java.nio.charset.StandardCharsets.UTF_8)), "HmacSHA256"));
            return m.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static SecretBox random() { byte[] k = new byte[32]; RANDOM.nextBytes(k); return new SecretBox(k); }

    public byte[] seal(byte[] plain, byte[] aad) {
        try {
            byte[] nonce = new byte[12];
            RANDOM.nextBytes(nonce);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, nonce));
            if (aad != null) c.updateAAD(aad);
            byte[] ct = c.doFinal(plain);
            return ByteBuffer.allocate(12 + ct.length).put(nonce).put(ct).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public byte[] open(byte[] sealed, byte[] aad) {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Arrays.copyOf(sealed, 12)));
            if (aad != null) c.updateAAD(aad);
            return c.doFinal(sealed, 12, sealed.length - 12);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("secret cannot be opened", e);
        }
    }
}
