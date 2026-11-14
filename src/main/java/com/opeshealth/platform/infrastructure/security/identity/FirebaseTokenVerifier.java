package com.opeshealth.platform.infrastructure.security.identity;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.opeshealth.platform.application.identity.ExternalIdentity;
import com.opeshealth.platform.application.identity.IdentityException;
import com.opeshealth.platform.application.identity.IdentityException.Reason;
import com.opeshealth.platform.application.identity.JwksSource;
import com.opeshealth.platform.application.identity.TokenVerifier;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Option A: verifies a Firebase ID token offline against the pinned Google securetoken keys (docs/IDENTITY_THREAT_MODEL.md T1-T7).
 * Order matters: size, structure, algorithm allow-list and header hygiene are checked BEFORE any key is looked up, the signature
 * BEFORE any claim is trusted. Nothing but issuer, subject and the second-factor marker leaves this class as an authority.
 */
public final class FirebaseTokenVerifier implements TokenVerifier {
    public static final String ISSUER_PREFIX = "https://securetoken.google.com/";
    public static final int MAX_TOKEN_CHARS = 8192;
    public static final Duration MAX_SKEW = Duration.ofMinutes(5);
    /** Firebase ID tokens live one hour; anything longer was not minted by Firebase Auth. */
    public static final Duration MAX_LIFETIME = Duration.ofHours(1);

    private final String projectId;
    private final String issuer;
    private final JwksSource keys;
    private final Clock clock;
    private final Duration skew;

    public FirebaseTokenVerifier(String projectId, JwksSource keys, Clock clock, Duration skew) {
        if (projectId == null || !projectId.matches("[a-z0-9][a-z0-9-]{4,62}")) throw new IllegalStateException("opes.security.identity.firebase.project-id is missing or malformed");
        if (skew == null || skew.isNegative() || skew.compareTo(MAX_SKEW) > 0) throw new IllegalStateException("clock skew must be between 0 and " + MAX_SKEW.toSeconds() + " seconds");
        this.projectId = projectId;
        this.issuer = ISSUER_PREFIX + projectId;
        this.keys = keys;
        this.clock = clock;
        this.skew = skew;
    }

    public String issuer() { return issuer; }

    @Override
    public ExternalIdentity verify(String token) {
        if (token == null || token.isEmpty() || token.length() > MAX_TOKEN_CHARS || token.chars().filter(c -> c == '.').count() != 2) throw new IdentityException(Reason.MALFORMED);
        SignedJWT jwt;
        JWTClaimsSet claims;
        try {
            jwt = SignedJWT.parse(token); // refuses alg=none (PlainJWT) and encrypted tokens: not a JWS
        } catch (Exception e) {
            throw new IdentityException(looksUnsecured(token) ? Reason.ALGORITHM : Reason.MALFORMED);
        }
        JWSHeader h = jwt.getHeader();
        if (!JWSAlgorithm.RS256.equals(h.getAlgorithm())) throw new IdentityException(Reason.ALGORITHM);
        // A token must never tell the verifier where its key is.
        if (h.getJWK() != null || h.getJWKURL() != null || h.getX509CertURL() != null || (h.getX509CertChain() != null && !h.getX509CertChain().isEmpty())
                || (h.getCriticalParams() != null && !h.getCriticalParams().isEmpty())) throw new IdentityException(Reason.HEADER);
        String kid = h.getKeyID();
        if (kid == null || kid.isBlank() || kid.length() > 128) throw new IdentityException(Reason.KEY);
        RSAPublicKey key = keys.key(kid).orElseThrow(() -> new IdentityException(Reason.KEY));
        try {
            if (!jwt.verify(new RSASSAVerifier(key))) throw new IdentityException(Reason.SIGNATURE);
            claims = jwt.getJWTClaimsSet();
        } catch (IdentityException e) {
            throw e;
        } catch (Exception e) {
            throw new IdentityException(Reason.SIGNATURE);
        }
        if (!issuer.equals(claims.getIssuer())) throw new IdentityException(Reason.ISSUER);
        List<String> aud = claims.getAudience();
        if (aud == null || aud.size() != 1 || !projectId.equals(aud.get(0))) throw new IdentityException(Reason.AUDIENCE);
        String sub = claims.getSubject();
        if (sub == null || sub.isBlank() || sub.length() > 128) throw new IdentityException(Reason.SUBJECT);
        Instant now = clock.instant();
        Instant exp = instant(claims.getExpirationTime()), iat = instant(claims.getIssueTime());
        if (exp == null || iat == null) throw new IdentityException(Reason.MALFORMED);
        if (!now.isBefore(exp.plus(skew))) throw new IdentityException(Reason.EXPIRED);
        if (iat.isAfter(now.plus(skew))) throw new IdentityException(Reason.NOT_YET_VALID);
        Instant nbf = instant(claims.getNotBeforeTime());
        if (nbf != null && nbf.isAfter(now.plus(skew))) throw new IdentityException(Reason.NOT_YET_VALID);
        Instant authTime;
        try {
            authTime = instant(claims.getDateClaim("auth_time"));
        } catch (Exception e) {
            throw new IdentityException(Reason.MALFORMED);
        }
        if (authTime != null && authTime.isAfter(now.plus(skew))) throw new IdentityException(Reason.NOT_YET_VALID);
        if (!exp.isAfter(iat) || Duration.between(iat, exp).compareTo(MAX_LIFETIME) > 0) throw new IdentityException(Reason.LIFETIME);
        boolean secondFactor = claims.getClaim("firebase") instanceof Map<?, ?> fb && fb.get("sign_in_second_factor") instanceof String s && !s.isBlank();
        // Deliberately NOT forwarded: every other claim. Roles, tenant and facility claims of a Firebase token are not an authority (T14, T18);
        // tenant_id is passed only so that the mapper can refuse a token that disagrees with the membership.
        Object claimedTenant = claims.getClaim("tenant_id");
        return new ExternalIdentity(issuer, sub, secondFactor, claimedTenant == null ? Map.of() : Map.of("tenant_id", claimedTenant));
    }

    private static Instant instant(Date d) { return d == null ? null : d.toInstant(); }

    private static boolean looksUnsecured(String token) {
        try {
            String header = new String(java.util.Base64.getUrlDecoder().decode(token.substring(0, token.indexOf('.'))), java.nio.charset.StandardCharsets.UTF_8);
            return header.replace(" ", "").toLowerCase(java.util.Locale.ROOT).contains("\"alg\":\"none\"");
        } catch (Exception e) {
            return false;
        }
    }
}
