package com.opeshealth.platform.infrastructure.security;

import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Verification of Firebase Auth ID tokens (identity bridge option A, D230). Rules follow Firebase's documented checks:
 * RS256 only (alg=none and HS* are rejected by the decoder), signature from the key set by {@code kid}, exp/nbf/iat with a bounded skew,
 * iss = https://securetoken.google.com/&lt;project&gt;, aud = &lt;project&gt;, non-empty sub of at most 128 chars, auth_time not in the future.
 * No network access happens here: the key source (JWKS URI or a fixed public key in tests) is chosen by the caller.
 */
public final class FirebaseTokens {
    public static final Duration MAX_SKEW = Duration.ofMinutes(2);

    private FirebaseTokens() {}

    public static String issuer(String projectId) { return "https://securetoken.google.com/" + projectId; }

    /** Hosts the signing keys may be fetched from: Google's securetoken key set only (finding F3, D247). */
    public static final java.util.Set<String> JWKS_HOSTS = java.util.Set.of("www.googleapis.com");

    /** Fails closed (startup failure) unless the JWKS URI is https on an allowed host, without user-info. */
    public static String requireTrustedJwksUri(String jwksUri) {
        java.net.URI u;
        try {
            u = java.net.URI.create(jwksUri == null ? "" : jwksUri.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("opes.security.firebase-jwks-uri is not a valid URI");
        }
        if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null || !JWKS_HOSTS.contains(u.getHost().toLowerCase(java.util.Locale.ROOT)) || u.getUserInfo() != null)
            throw new IllegalStateException("opes.security.firebase-jwks-uri must be an https URI on " + JWKS_HOSTS + " (JWKS host allow-list)");
        return u.toString();
    }

    public static JwtDecoder decoder(String projectId, String jwksUri, Clock clock) {
        jwksUri = requireTrustedJwksUri(jwksUri);
        NimbusJwtDecoder d = NimbusJwtDecoder.withJwkSetUri(jwksUri).jwsAlgorithm(SignatureAlgorithm.RS256).build();
        d.setJwtValidator(validator(projectId, clock));
        return d;
    }

    /** Test seam: same validation, key supplied directly (synthetic keys; no JWKS fetch). */
    public static JwtDecoder decoderForKey(RSAPublicKey key, String projectId, Clock clock) {
        NimbusJwtDecoder d = NimbusJwtDecoder.withPublicKey(key).signatureAlgorithm(SignatureAlgorithm.RS256).build();
        d.setJwtValidator(validator(projectId, clock));
        return d;
    }

    public static OAuth2TokenValidator<Jwt> validator(String projectId, Clock clock) {
        if (projectId == null || projectId.isBlank()) throw new IllegalStateException("opes.security.firebase-project-id is required in firebase mode");
        JwtTimestampValidator timestamps = new JwtTimestampValidator(MAX_SKEW);
        timestamps.setClock(clock);
        return new DelegatingOAuth2TokenValidator<>(timestamps, new JwtIssuerValidator(issuer(projectId)), audience(projectId), claims(clock));
    }

    private static OAuth2TokenValidator<Jwt> audience(String projectId) {
        return jwt -> {
            List<String> aud = jwt.getAudience();
            return aud != null && aud.size() == 1 && aud.get(0).equals(projectId) ? OAuth2TokenValidatorResult.success() : fail("audience must be exactly the Firebase project");
        };
    }

    private static OAuth2TokenValidator<Jwt> claims(Clock clock) {
        return jwt -> {
            String sub = jwt.getSubject();
            if (sub == null || sub.isBlank() || sub.length() > 128) return fail("sub must be a non-empty string of at most 128 characters");
            Instant now = clock.instant();
            if (jwt.getIssuedAt() == null || jwt.getIssuedAt().isAfter(now.plus(MAX_SKEW))) return fail("iat missing or in the future");
            Object authTime = jwt.getClaim("auth_time");
            if (authTime instanceof Number n && Instant.ofEpochSecond(n.longValue()).isAfter(now.plus(MAX_SKEW))) return fail("auth_time in the future");
            return OAuth2TokenValidatorResult.success();
        };
    }

    private static OAuth2TokenValidatorResult fail(String message) {
        return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", message, null));
    }
}
