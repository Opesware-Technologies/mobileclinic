package com.opeshealth.platform.infrastructure.security;

import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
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
 * Verification of Keycloak access tokens (D1510; owner baseline item 38: Keycloak OIDC is the primary identity broker). Checks: RS256 signature from the
 * realm's published keys (alg=none and HS* are rejected), issuer pinned to the realm, audience must contain the API's client id (the realm imports an audience
 * mapper), exp/nbf with a bounded skew, non-empty sub. Tenant, facility scope and roles are mapped afterwards by KeycloakJwtConverter or, with
 * {@code opes.security.identity.claim-source=membership}, read from the membership row on every request (suspension and scope changes take effect on the next request).
 */
public final class KeycloakTokens {
    public static final Duration MAX_SKEW = Duration.ofSeconds(60);

    private KeycloakTokens() {}

    /** Keys are discovered lazily from the realm issuer on first use (no network at startup). */
    public static JwtDecoder decoder(String issuer, String audience, Clock clock) {
        String https = requireHttps(issuer);
        OAuth2TokenValidator<Jwt> validator = validator(issuer, audience, clock);   // config errors still fail at boot
        // The realm's discovery document and keys are fetched on the FIRST token, not at boot: the app must start (and answer health)
        // even when Keycloak is not up yet, e.g. container start order on a single VPS. Validation is unchanged.
        return new org.springframework.security.oauth2.jwt.SupplierJwtDecoder(() -> {
            NimbusJwtDecoder d = NimbusJwtDecoder.withIssuerLocation(https).jwsAlgorithm(SignatureAlgorithm.RS256).build();
            d.setJwtValidator(validator);
            return d;
        });
    }

    /** Test seam: same validation, key supplied directly (synthetic keys; no network). */
    public static JwtDecoder decoderForKey(RSAPublicKey key, String issuer, String audience, Clock clock) {
        NimbusJwtDecoder d = NimbusJwtDecoder.withPublicKey(key).signatureAlgorithm(SignatureAlgorithm.RS256).build();
        d.setJwtValidator(validator(issuer, audience, clock));
        return d;
    }

    public static OAuth2TokenValidator<Jwt> validator(String issuer, String audience, Clock clock) {
        if (issuer == null || issuer.isBlank()) throw new IllegalStateException("spring.security.oauth2.resourceserver.jwt.issuer-uri (the Keycloak realm URL) is required in keycloak mode");
        if (audience == null || audience.isBlank()) throw new IllegalStateException("opes.security.keycloak-audience is required in keycloak mode");
        JwtTimestampValidator timestamps = new JwtTimestampValidator(MAX_SKEW);
        timestamps.setClock(clock);
        OAuth2TokenValidator<Jwt> aud = jwt -> {
            List<String> a = jwt.getAudience();
            return a != null && a.contains(audience) ? OAuth2TokenValidatorResult.success() : fail("audience does not include the API client");
        };
        OAuth2TokenValidator<Jwt> sub = jwt -> jwt.getSubject() == null || jwt.getSubject().isBlank() || jwt.getSubject().length() > 128
                ? fail("sub must be a non-empty string of at most 128 characters") : OAuth2TokenValidatorResult.success();
        OAuth2TokenValidator<Jwt> exp = jwt -> jwt.getExpiresAt() == null ? fail("exp is required") : OAuth2TokenValidatorResult.success();
        return new DelegatingOAuth2TokenValidator<>(timestamps, new JwtIssuerValidator(issuer), aud, sub, exp);
    }

    private static String requireHttps(String issuer) {
        if (issuer == null || !issuer.toLowerCase(java.util.Locale.ROOT).startsWith("https://"))
            throw new IllegalStateException("the Keycloak issuer must be an https URL (behind the TLS proxy)");
        return issuer;
    }

    private static OAuth2TokenValidatorResult fail(String message) { return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", message, null)); }
}
