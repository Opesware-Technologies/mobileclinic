package com.opeshealth.platform.infrastructure.security.identity;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.opeshealth.platform.application.identity.BackendTokens;
import com.opeshealth.platform.application.identity.ExternalIdentity;
import com.opeshealth.platform.application.identity.IdentityDirectory.Membership;
import com.opeshealth.platform.application.identity.IdentityException;
import com.opeshealth.platform.application.identity.IdentityException.Reason;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Option B adapter: mints and verifies the short-lived backend token (HS256, own {@code typ}, fixed issuer and audience, {@code jti}).
 * The token names the upstream issuer and subject, the tenant and the membership version; it carries NO roles and NO facilities:
 * those are read from the membership on every request (MembershipClaimMapper), which also refuses a token whose tenant or version no
 * longer match. Production note: an asymmetric key held in a KMS should replace the shared secret before this option is chosen.
 */
public final class BackendTokenService implements BackendTokens {
    public static final String ISSUER = "opes-identity-bridge";
    public static final String AUDIENCE = "opes-api";
    public static final JOSEObjectType TYPE = new JOSEObjectType("opes-at+jwt");
    public static final Duration MAX_TTL = Duration.ofMinutes(15);
    private static final Duration SKEW = Duration.ofSeconds(30);

    private final byte[] secret;
    private final Clock clock;
    private final Duration ttl;

    public BackendTokenService(String secret, Clock clock, Duration ttl) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) throw new IllegalStateException("opes.security.identity.exchange.signing-secret must be at least 32 bytes");
        if (ttl == null || ttl.compareTo(Duration.ofSeconds(30)) < 0 || ttl.compareTo(MAX_TTL) > 0) throw new IllegalStateException("exchange token lifetime must be between 30 seconds and 15 minutes");
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.clock = clock;
        this.ttl = ttl;
    }

    @Override
    public Issued issue(ExternalIdentity id, Membership m) {
        Instant now = clock.instant(), exp = now.plus(ttl);
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(ISSUER).audience(AUDIENCE).subject(id.subject()).jwtID(UUID.randomUUID().toString())
                .issueTime(Date.from(now)).expirationTime(Date.from(exp)).claim("uis", id.issuer()).claim("tenant_id", m.tenantId()).claim("mver", m.version())
                .claim("mfa", id.secondFactor()).build();
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(TYPE).build(), claims);
            jwt.sign(new MACSigner(secret));
            return new Issued(jwt.serialize(), exp, ttl.toSeconds());
        } catch (Exception e) {
            throw new IllegalStateException("backend token could not be signed", e);
        }
    }

    @Override
    public ExternalIdentity verify(String token) {
        if (token == null || token.isEmpty() || token.length() > FirebaseTokenVerifier.MAX_TOKEN_CHARS || token.chars().filter(c -> c == '.').count() != 2) throw new IdentityException(Reason.MALFORMED);
        JWTClaimsSet c;
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm()) || !TYPE.equals(jwt.getHeader().getType())) throw new IdentityException(Reason.ALGORITHM);
            if (!jwt.verify(new MACVerifier(secret))) throw new IdentityException(Reason.SIGNATURE);
            c = jwt.getJWTClaimsSet();
        } catch (IdentityException e) {
            throw e;
        } catch (Exception e) {
            throw new IdentityException(Reason.MALFORMED);
        }
        if (!ISSUER.equals(c.getIssuer())) throw new IdentityException(Reason.ISSUER);
        if (!List.of(AUDIENCE).equals(c.getAudience())) throw new IdentityException(Reason.AUDIENCE);
        Instant now = clock.instant();
        if (c.getExpirationTime() == null || c.getIssueTime() == null) throw new IdentityException(Reason.MALFORMED);
        Instant exp = c.getExpirationTime().toInstant(), iat = c.getIssueTime().toInstant();
        if (!now.isBefore(exp)) throw new IdentityException(Reason.EXPIRED);
        if (iat.isAfter(now.plus(SKEW))) throw new IdentityException(Reason.NOT_YET_VALID);
        if (Duration.between(iat, exp).compareTo(MAX_TTL) > 0) throw new IdentityException(Reason.LIFETIME);
        if (c.getSubject() == null || c.getSubject().isBlank() || !(c.getClaim("uis") instanceof String uis) || uis.isBlank()
                || !(c.getClaim("tenant_id") instanceof String tenant) || !(c.getClaim("mver") instanceof Number mver)) throw new IdentityException(Reason.MALFORMED);
        return new ExternalIdentity(uis, c.getSubject(), Boolean.TRUE.equals(c.getClaim("mfa")), Map.of("tenant_id", tenant, "mver", mver.longValue()));
    }
}
