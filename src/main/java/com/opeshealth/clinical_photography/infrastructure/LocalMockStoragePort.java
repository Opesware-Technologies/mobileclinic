package com.opeshealth.clinical_photography.infrastructure;

import com.opeshealth.clinical_photography.application.StoragePort;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Local in-memory object store for development and tests (NOT for production: bytes vanish on restart). It mimics what a cloud signed URL does: the URL names the
 * operation, the key and an expiry and carries HMAC-SHA-256 (RFC 2104, FIPS 198-1) over them under a per-process random key, so a tampered or expired URL fails
 * {@link #verify}. {@link #head} computes the SHA-256 of the stored bytes.
 */
public class LocalMockStoragePort implements StoragePort {
    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
    private final byte[] secret = new byte[32];
    private final java.time.Clock clock;

    public LocalMockStoragePort() { this(java.time.Clock.systemUTC()); }

    public LocalMockStoragePort(java.time.Clock clock) { this.clock = clock; new SecureRandom().nextBytes(secret); }

    public void put(String key, byte[] bytes) { objects.put(key, bytes.clone()); }

    @Override public SignedUrl signUpload(String key, String contentType, long sizeBytes, Duration ttl) { return sign("PUT", key, ttl); }

    @Override public SignedUrl signDownload(String key, Duration ttl) { return sign("GET", key, ttl); }

    @Override public Optional<ObjectInfo> head(String key) {
        byte[] b = objects.get(key);
        return b == null ? Optional.empty() : Optional.of(new ObjectInfo(b.length, sha256(b)));
    }

    private SignedUrl sign(String method, String key, Duration ttl) {
        Instant exp = clock.instant().plus(ttl);
        return new SignedUrl("mock-storage://local/" + key + "?method=" + method + "&exp=" + exp.getEpochSecond() + "&sig=" + mac(method, key, exp.getEpochSecond()), method, exp);
    }

    /** True when the signature is genuine and the URL has not expired. */
    public boolean verify(String url) {
        try {
            String rest = url.substring("mock-storage://local/".length());
            int q = rest.indexOf('?');
            String key = rest.substring(0, q);
            Map<String, String> p = new java.util.HashMap<>();
            for (String kv : rest.substring(q + 1).split("&")) { int e = kv.indexOf('='); p.put(kv.substring(0, e), kv.substring(e + 1)); }
            long exp = Long.parseLong(p.get("exp"));
            return clock.instant().getEpochSecond() < exp && MessageDigest.isEqual(mac(p.get("method"), key, exp).getBytes(StandardCharsets.UTF_8), p.get("sig").getBytes(StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private String mac(String method, String key, long exp) {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(m.doFinal((method + "\n" + key + "\n" + exp).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static String sha256(byte[] b) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)); } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
