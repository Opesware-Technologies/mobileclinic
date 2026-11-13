package com.opeshealth.platform.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Step-up MFA token (HMAC-SHA256), port of Express issueStepUpMfaToken/verifyStepUpMfaToken. Secret has NO default. */
public class StepUpMfaService {
    public static final String SCOPE_CLINICAL_PHI_EXPORT = "CLINICAL_PHI_EXPORT";
    private static final int MIN_SECRET_BYTES = 32;
    private final byte[] secret;
    private final Clock clock;
    private final Duration ttl;

    public StepUpMfaService(String secret, Clock clock, Duration ttl) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("opes.security.step-up-secret must be set and at least 32 bytes");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.clock = clock;
        this.ttl = ttl;
    }

    public record Issued(String token, Instant verifiedAt, Instant expiresAt) {}

    public Issued issue(String tenantId, String actorId, String scope) {
        Instant now = clock.instant();
        Instant exp = now.plus(ttl);
        String payload = tenantId + "|" + actorId + "|" + scope + "|" + exp.getEpochSecond();
        String enc = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        return new Issued(enc + "." + sign(enc), now, exp);
    }

    /** Valid only for the same tenant, actor and scope, unexpired, with a constant-time signature check. */
    public boolean verify(String token, String tenantId, String actorId, String scope) {
        if (token == null) return false;
        int dot = token.indexOf(46);
        if (dot <= 0 || dot == token.length() - 1) return false;
        String enc = token.substring(0, dot);
        if (!MessageDigest.isEqual(sign(enc).getBytes(StandardCharsets.UTF_8),
                token.substring(dot + 1).getBytes(StandardCharsets.UTF_8))) return false;
        String[] p;
        try {
            p = new String(Base64.getUrlDecoder().decode(enc), StandardCharsets.UTF_8).split("\\|", -1);
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (p.length != 4) return false;
        long exp;
        try { exp = Long.parseLong(p[3]); } catch (NumberFormatException e) { return false; }
        return p[0].equals(tenantId) && p[1].equals(actorId) && p[2].equals(scope)
                && clock.instant().getEpochSecond() < exp;
    }

    private String sign(String enc) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(enc.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
