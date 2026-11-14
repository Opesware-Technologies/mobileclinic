package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.opeshealth.platform.infrastructure.security.FirebaseJwtConverter;
import com.opeshealth.platform.infrastructure.security.FirebaseTokens;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/**
 * D230/D231: Firebase ID token verification and claim mapping. Synthetic keys generated here; no network, no real project.
 * Threat cases from docs/IDENTITY_THREAT_MODEL.md: wrong audience (token of another project), wrong issuer, expired, not yet valid,
 * alg=none, HS256 with the public key as secret, wrong signing key, tampered payload, missing tenant, role escalation by unknown role.
 */
class FirebaseTokenTest {
    private static final String PROJECT = "opes-test-project";
    private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static KeyPair pair;
    private static KeyPair other;
    private static JwtDecoder decoder;

    @BeforeAll
    static void keys() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        pair = g.generateKeyPair();
        other = g.generateKeyPair();
        decoder = FirebaseTokens.decoderForKey((RSAPublicKey) pair.getPublic(), PROJECT, CLOCK);
    }

    private static JWTClaimsSet.Builder good() {
        return new JWTClaimsSet.Builder().issuer(FirebaseTokens.issuer(PROJECT)).audience(PROJECT).subject("user-1")
                .issueTime(Date.from(NOW.minusSeconds(60))).notBeforeTime(Date.from(NOW.minusSeconds(60))).expirationTime(Date.from(NOW.plusSeconds(3000)))
                .claim("auth_time", NOW.minusSeconds(60).getEpochSecond()).claim("tenant_id", "ten_a").claim("allowed_facility_ids", List.of("f1")).claim("roles", List.of("clinician"));
    }

    private static String sign(JWTClaimsSet claims, RSAPrivateKey key) throws Exception {
        SignedJWT t = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).keyID("k1").build(), claims);
        t.sign(new RSASSASigner(key));
        return t.serialize();
    }

    private static String signGood() throws Exception { return sign(good().build(), (RSAPrivateKey) pair.getPrivate()); }

    @Test
    void aValidTokenIsAcceptedAndMapsToTheTenantContext() throws Exception {
        Jwt jwt = decoder.decode(signGood());
        var ctx = FirebaseJwtConverter.toContext(jwt);
        assertThat(ctx.tenantId()).isEqualTo("ten_a");
        assertThat(ctx.roles()).containsExactly("clinician");
        assertThat(ctx.canAccessFacility("f1")).isTrue();
        assertThat(ctx.canAccessFacility("f2")).isFalse();
        assertThat(ctx.mfaVerified()).isFalse();
    }

    @Test
    void aTokenOfAnotherFirebaseProjectIsRejected() throws Exception {
        String t = sign(good().audience("someone-elses-project").issuer(FirebaseTokens.issuer("someone-elses-project")).build(), (RSAPrivateKey) pair.getPrivate());
        assertThatThrownBy(() -> decoder.decode(t)).isInstanceOf(JwtException.class);
    }

    @Test
    void wrongIssuerOrAudienceAloneIsRejected() throws Exception {
        assertThatThrownBy(() -> decoder.decode(sign(good().issuer("https://evil.example/" + PROJECT).build(), (RSAPrivateKey) pair.getPrivate()))).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode(sign(good().audience("other").build(), (RSAPrivateKey) pair.getPrivate()))).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode(sign(good().audience(List.of(PROJECT, "other")).build(), (RSAPrivateKey) pair.getPrivate()))).isInstanceOf(JwtException.class);
    }

    @Test
    void keycloakStyleTokenWithoutFirebaseIssuerIsRejected() throws Exception {
        String t = sign(new JWTClaimsSet.Builder().issuer("https://keycloak.example/realms/opes").audience(PROJECT).subject("u").issueTime(Date.from(NOW.minusSeconds(5)))
                .expirationTime(Date.from(NOW.plusSeconds(300))).claim("tenant_id", "ten_a").claim("realm_access", Map.of("roles", List.of("admin"))).build(), (RSAPrivateKey) pair.getPrivate());
        assertThatThrownBy(() -> decoder.decode(t)).isInstanceOf(JwtException.class);
    }

    @Test
    void expiredAndNotYetValidTokensAreRejected() throws Exception {
        assertThatThrownBy(() -> decoder.decode(sign(good().expirationTime(Date.from(NOW.minusSeconds(600))).build(), (RSAPrivateKey) pair.getPrivate()))).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode(sign(good().notBeforeTime(Date.from(NOW.plusSeconds(3600))).build(), (RSAPrivateKey) pair.getPrivate()))).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode(sign(good().issueTime(Date.from(NOW.plusSeconds(3600))).build(), (RSAPrivateKey) pair.getPrivate()))).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode(sign(good().claim("auth_time", NOW.plusSeconds(3600).getEpochSecond()).build(), (RSAPrivateKey) pair.getPrivate()))).isInstanceOf(JwtException.class);
    }

    @Test
    void missingOrOversizedSubjectIsRejected() throws Exception {
        assertThatThrownBy(() -> decoder.decode(sign(good().subject("").build(), (RSAPrivateKey) pair.getPrivate()))).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode(sign(good().subject("x".repeat(129)).build(), (RSAPrivateKey) pair.getPrivate()))).isInstanceOf(JwtException.class);
    }

    @Test
    void algNoneIsRejected() {
        String plain = new PlainJWT(good().build()).serialize();
        assertThatThrownBy(() -> decoder.decode(plain)).isInstanceOf(JwtException.class);
    }

    @Test
    void hmacTokenSignedWithThePublicKeyAsSecretIsRejected() throws Exception {
        byte[] secret = pair.getPublic().getEncoded();
        SignedJWT t = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), good().build());
        t.sign(new com.nimbusds.jose.crypto.MACSigner(java.util.Arrays.copyOf(secret, 64)));
        assertThatThrownBy(() -> decoder.decode(t.serialize())).isInstanceOf(JwtException.class);
    }

    @Test
    void aTokenSignedByAnotherKeyOrTamperedAfterSigningIsRejected() throws Exception {
        assertThatThrownBy(() -> decoder.decode(sign(good().build(), (RSAPrivateKey) other.getPrivate()))).isInstanceOf(JwtException.class);
        String[] parts = signGood().split("\\.");
        String evil = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(good().claim("tenant_id", "ten_victim").build().toString().getBytes());
        assertThatThrownBy(() -> decoder.decode(parts[0] + "." + evil + "." + parts[2])).isInstanceOf(JwtException.class);
    }

    @Test
    void missingTenantClaimFailsClosed() throws Exception {
        Jwt jwt = decoder.decode(sign(good().claim("tenant_id", null).build(), (RSAPrivateKey) pair.getPrivate()));
        assertThatThrownBy(() -> FirebaseJwtConverter.toContext(jwt)).isInstanceOf(IllegalArgumentException.class);
        Jwt blank = decoder.decode(sign(good().claim("tenant_id", " ").build(), (RSAPrivateKey) pair.getPrivate()));
        assertThatThrownBy(() -> FirebaseJwtConverter.toContext(blank)).isInstanceOf(IllegalArgumentException.class);
        Jwt notString = decoder.decode(sign(good().claim("tenant_id", 5).build(), (RSAPrivateKey) pair.getPrivate()));
        assertThatThrownBy(() -> FirebaseJwtConverter.toContext(notString)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unknownRolesAreDroppedAndRealmAccessIsNotTrusted() throws Exception {
        Jwt jwt = decoder.decode(sign(good().claim("roles", List.of("clinician", "root", "superuser")).claim("realm_access", Map.of("roles", List.of("saas_admin"))).build(), (RSAPrivateKey) pair.getPrivate()));
        assertThat(FirebaseJwtConverter.roles(jwt)).containsExactly("clinician");
        assertThat(FirebaseJwtConverter.authorities(jwt)).extracting("authority").containsExactly("ROLE_clinician");
    }

    @Test
    void mfaIsTrueOnlyWithASecondFactorAndAStaffRole() throws Exception {
        Jwt mfa = decoder.decode(sign(good().claim("firebase", Map.of("sign_in_provider", "password", "sign_in_second_factor", "phone")).build(), (RSAPrivateKey) pair.getPrivate()));
        assertThat(FirebaseJwtConverter.toContext(mfa).mfaVerified()).isTrue();
        Jwt noFactor = decoder.decode(sign(good().claim("firebase", Map.of("sign_in_provider", "password")).build(), (RSAPrivateKey) pair.getPrivate()));
        assertThat(FirebaseJwtConverter.toContext(noFactor).mfaVerified()).isFalse();
        Jwt patient = decoder.decode(sign(good().claim("roles", List.of("patient")).claim("firebase", Map.of("sign_in_second_factor", "phone")).build(), (RSAPrivateKey) pair.getPrivate()));
        assertThat(FirebaseJwtConverter.toContext(patient).mfaVerified()).isFalse();
    }

    @Test
    void theValidatorRefusesToBuildWithoutAProjectId() {
        assertThatThrownBy(() -> FirebaseTokens.validator(" ", CLOCK)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> FirebaseTokens.validator(null, CLOCK)).isInstanceOf(IllegalStateException.class);
    }
}
