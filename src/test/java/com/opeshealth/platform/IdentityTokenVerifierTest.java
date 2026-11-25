package com.opeshealth.platform;

import static com.opeshealth.platform.SyntheticIdentity.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.opeshealth.platform.application.identity.ExternalIdentity;
import com.opeshealth.platform.application.identity.IdentityDirectory.Membership;
import com.opeshealth.platform.application.identity.IdentityException;
import com.opeshealth.platform.application.identity.IdentityException.Reason;
import com.opeshealth.platform.application.identity.IdentityPolicy;
import com.opeshealth.platform.application.identity.SignedClaimMapper;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.security.KeycloakJwtConverter;
import com.opeshealth.platform.infrastructure.security.ProductionSecurityGuard;
import com.opeshealth.platform.infrastructure.security.SecurityProperties;
import com.opeshealth.platform.infrastructure.security.identity.BackendTokenService;
import com.opeshealth.platform.infrastructure.security.identity.BrokeredJwtMapper;
import com.opeshealth.platform.infrastructure.security.identity.CachingJwksSource;
import com.opeshealth.platform.infrastructure.security.identity.FirebaseTokenVerifier;
import com.opeshealth.platform.infrastructure.security.identity.IdentityBridgeFactory;
import com.opeshealth.platform.infrastructure.security.identity.IdentityProperties;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Token acceptance of the identity bridge (docs/IDENTITY_THREAT_MODEL.md M1-M11, M19, M20, M32-M34). Pure unit tests: RSA keys are
 * generated here, the JWKS endpoint is a fake of the fetcher port, the clock is injected. No network, no real key or project.
 */
class IdentityTokenVerifierTest {
    private static Key google;      // the "identity provider" signing key
    private static Key rotated;     // a second provider key (rotation)
    private static Key attacker;    // a key the provider never published
    private MutableClock clock;
    private FakeFetcher fetcher;
    private FirebaseTokenVerifier verifier;

    @BeforeAll
    static void keys() {
        google = newKey("kid-google-1");
        rotated = newKey("kid-google-2");
        attacker = newKey("kid-attacker");
    }

    @BeforeEach
    void setUp() {
        clock = new MutableClock(T0);
        fetcher = new FakeFetcher(jwks(google));
        verifier = new FirebaseTokenVerifier(PROJECT, source(fetcher), clock, Duration.ofSeconds(60));
    }

    private CachingJwksSource source(FakeFetcher f) {
        return new CachingJwksSource(f, JWKS_URI, IdentityBridgeFactory.JWKS_HOSTS, clock, Duration.ofHours(1), Duration.ofSeconds(60), Duration.ofHours(24));
    }

    private void rejected(String token, Reason reason) {
        assertThatThrownBy(() -> verifier.verify(token)).isInstanceOfSatisfying(IdentityException.class, e -> assertThat(e.reason()).isEqualTo(reason));
    }

    // ---- happy path ----------------------------------------------------------------------------------------------------------------------

    @Test
    void validTokenYieldsIssuerAndSubjectOnly() {
        ExternalIdentity id = verifier.verify(token(google, "uid-1", T0, b -> b.claim("role", "admin").claim("allowed_facility_ids", List.of("f9"))));
        assertThat(id.issuer()).isEqualTo(ISSUER);
        assertThat(id.subject()).isEqualTo("uid-1");
        assertThat(id.secondFactor()).isFalse();
        assertThat(id.claims()).as("no authorisation claim of a Firebase token is forwarded (M18)").isEmpty();
    }

    @Test
    void mfaOnlyFromTheSignedSecondFactorClaim() {
        assertThat(verifier.verify(token(google, "u", T0, b -> b.claim("firebase", Map.of("sign_in_provider", "password", "sign_in_second_factor", "phone")))).secondFactor()).isTrue();
        assertThat(verifier.verify(token(google, "u", T0, b -> b.claim("amr", List.of("mfa")).claim("mfa", true))).secondFactor()).as("an amr/mfa claim proves nothing in a Firebase token").isFalse();
    }

    // ---- M1/M2: algorithm ----------------------------------------------------------------------------------------------------------------

    @Test
    void algNoneIsRejected() {
        String payload = b64("{\"iss\":\"" + ISSUER + "\",\"aud\":\"" + PROJECT + "\",\"sub\":\"uid-1\",\"iat\":" + T0.getEpochSecond() + ",\"exp\":" + (T0.getEpochSecond() + 600) + "}");
        for (String alg : List.of("none", "None", "NONE", "nOnE")) {
            String header = b64("{\"alg\":\"" + alg + "\",\"kid\":\"" + google.kid() + "\"}");
            assertThatThrownBy(() -> verifier.verify(header + "." + payload + ".")).isInstanceOf(IdentityException.class);
            assertThatThrownBy(() -> verifier.verify(header + "." + payload + ".AAAA")).isInstanceOf(IdentityException.class);
        }
        rejected(b64("{\"alg\":\"none\"}") + "." + payload + ".", Reason.ALGORITHM);
        assertThat(fetcher.calls).as("an unsecured token never triggers a key fetch").isZero();
    }

    @Test
    void hmacSignedWithThePublicKeyIsRejected() throws Exception {
        // classic RS256 -> HS256 confusion: the attacker knows the PUBLIC key and uses it as an HMAC secret
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(ISSUER).audience(PROJECT).subject("uid-1").issueTime(Date.from(T0)).expirationTime(Date.from(T0.plusSeconds(600))).build();
        for (JWSAlgorithm alg : List.of(JWSAlgorithm.HS256, JWSAlgorithm.HS384, JWSAlgorithm.HS512)) {
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(alg).keyID(google.kid()).build(), claims);
            jwt.sign(new MACSigner(java.util.Arrays.copyOf(google.pub().getEncoded(), 64)));
            rejected(jwt.serialize(), Reason.ALGORITHM);
        }
        assertThat(fetcher.calls).isZero();
    }

    @Test
    void otherAsymmetricAlgorithmsAreRejected() {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(ISSUER).audience(PROJECT).subject("uid-1").issueTime(Date.from(T0)).expirationTime(Date.from(T0.plusSeconds(600))).build();
        for (JWSAlgorithm alg : List.of(JWSAlgorithm.RS384, JWSAlgorithm.RS512, JWSAlgorithm.PS256))
            rejected(sign(google, new JWSHeader.Builder(alg).keyID(google.kid()).build(), claims), Reason.ALGORITHM);
    }

    // ---- M3: kid confusion ---------------------------------------------------------------------------------------------------------------

    @Test
    void unknownKidIsRejected() { rejected(token(attacker, "uid-1", T0, null), Reason.KEY); }

    @Test
    void missingKidIsRejected() {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(ISSUER).audience(PROJECT).subject("uid-1").issueTime(Date.from(T0)).expirationTime(Date.from(T0.plusSeconds(600))).build();
        rejected(sign(google, new JWSHeader.Builder(JWSAlgorithm.RS256).build(), claims), Reason.KEY);
    }

    @Test
    void kidOfAnotherKeyIsRejected() {
        // signed by the attacker but naming the provider's kid; and signed by one provider key while naming the other
        rejected(token(attacker, google.kid(), "uid-1", T0, null), Reason.SIGNATURE);
        fetcher.body = jwks(google, rotated);
        clock.plusSeconds(61);
        rejected(token(rotated, google.kid(), "uid-1", clock.instant(), null), Reason.SIGNATURE);
        assertThat(verifier.verify(token(rotated, "uid-1", clock.instant(), null)).subject()).isEqualTo("uid-1");
    }

    @Test
    void kidWithPathOrUrlCharactersIsJustAnUnknownKey() {
        for (String kid : List.of("../../etc/passwd", "https://evil.example/jwks.json", "kid-google-1 ", "KID-GOOGLE-1", "x".repeat(200)))
            assertThatThrownBy(() -> verifier.verify(token(attacker, kid, "uid-1", T0, null))).isInstanceOf(IdentityException.class);
        assertThat(fetcher.lastUri).as("the kid never changes where keys are fetched from").isIn(null, JWKS_URI);
    }

    @Test
    void embeddedJwkHeaderIsRejected() {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(ISSUER).audience(PROJECT).subject("uid-1").issueTime(Date.from(T0)).expirationTime(Date.from(T0.plusSeconds(600))).build();
        // the attacker ships its own public key (jwk) or a pointer to it (jku / x5u) inside the token, named like the provider's kid
        rejected(sign(attacker, new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(google.kid()).jwk(attacker.jwk().toPublicJWK()).build(), claims), Reason.HEADER);
        rejected(sign(attacker, new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(google.kid()).jwkURL(URI.create("https://evil.example/jwks.json")).build(), claims), Reason.HEADER);
        rejected(sign(attacker, new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(google.kid()).x509CertURL(URI.create("https://evil.example/cert.pem")).build(), claims), Reason.HEADER);
        rejected(sign(google, new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(google.kid()).criticalParams(Set.of("exp")).build(), claims), Reason.HEADER);
        assertThat(fetcher.calls).isZero();
    }

    @Test
    void tamperedPayloadIsRejected() {
        String[] p = token(google, "uid-1", T0, null).split("\\.");
        String forged = b64("{\"iss\":\"" + ISSUER + "\",\"aud\":\"" + PROJECT + "\",\"sub\":\"uid-admin\",\"iat\":" + T0.getEpochSecond() + ",\"exp\":" + (T0.getEpochSecond() + 600) + "}");
        rejected(p[0] + "." + forged + "." + p[2], Reason.SIGNATURE);
    }

    // ---- M4/M5: audience and issuer ------------------------------------------------------------------------------------------------------

    @Test
    void tokenOfAnotherFirebaseProjectIsRejected() {
        // genuinely signed by the provider, but minted for a project anyone can create
        rejected(token(google, "uid-1", T0, b -> b.issuer("https://securetoken.google.com/attacker-project").audience("attacker-project")), Reason.ISSUER);
        rejected(token(google, "uid-1", T0, b -> b.audience("attacker-project")), Reason.AUDIENCE);
        rejected(token(google, "uid-1", T0, b -> b.issuer("https://securetoken.google.com/attacker-project")), Reason.ISSUER);
    }

    @Test
    void multipleAudiencesAreRejected() {
        rejected(token(google, "uid-1", T0, b -> b.audience(List.of(PROJECT, "attacker-project"))), Reason.AUDIENCE);
        rejected(token(google, "uid-1", T0, b -> b.audience(List.of())), Reason.AUDIENCE);
        rejected(token(google, "uid-1", T0, b -> b.audience(PROJECT.toUpperCase())), Reason.AUDIENCE);
    }

    @Test
    void wrongIssuerIsRejected() {
        for (String iss : List.of("https://accounts.google.com", "https://session.firebase.google.com/" + PROJECT, ISSUER + "/", "http://securetoken.google.com/" + PROJECT,
                "https://securetoken.google.com.evil.example/" + PROJECT, PROJECT))
            rejected(token(google, "uid-1", T0, b -> b.issuer(iss)), Reason.ISSUER);
        rejected(token(google, "uid-1", T0, b -> b.issuer(null)), Reason.ISSUER);
    }

    @Test
    void missingSubjectIsRejected() {
        rejected(token(google, "uid-1", T0, b -> b.subject(null)), Reason.SUBJECT);
        rejected(token(google, "uid-1", T0, b -> b.subject("  ")), Reason.SUBJECT);
        rejected(token(google, "uid-1", T0, b -> b.subject("x".repeat(129))), Reason.SUBJECT);
    }

    // ---- M6: time ------------------------------------------------------------------------------------------------------------------------

    @Test
    void expiredTokenIsRejected() {
        String t = token(google, "uid-1", T0, null); // exp = T0 + 3590
        clock.set(T0.plusSeconds(3590 + 59));
        assertThatCode(() -> verifier.verify(t)).as("inside the skew").doesNotThrowAnyException();
        clock.set(T0.plusSeconds(3590 + 60));
        rejected(t, Reason.EXPIRED);
        clock.set(T0.plus(Duration.ofDays(30)));
        rejected(t, Reason.EXPIRED);
    }

    @Test
    void tokenIssuedInTheFutureIsRejected() {
        rejected(token(google, "uid-1", T0.plusSeconds(200), null), Reason.NOT_YET_VALID); // iat = T0 + 190 > T0 + 60
        assertThatCode(() -> verifier.verify(token(google, "uid-1", T0.plusSeconds(60), null))).as("iat 50 s ahead is inside the skew").doesNotThrowAnyException();
        rejected(token(google, "uid-1", T0, b -> b.notBeforeTime(Date.from(T0.plusSeconds(120)))), Reason.NOT_YET_VALID);
        rejected(token(google, "uid-1", T0, b -> b.claim("auth_time", T0.plusSeconds(3600).getEpochSecond())), Reason.NOT_YET_VALID);
    }

    @Test
    void overLongLifetimeIsRejected() {
        // a token that claims to live a day was not minted by Firebase Auth; without the bound a leaked one would be replayable for a day
        rejected(token(google, "uid-1", T0, b -> b.expirationTime(Date.from(T0.plus(Duration.ofDays(1))))), Reason.LIFETIME);
        rejected(token(google, "uid-1", T0, b -> b.issueTime(Date.from(T0)).expirationTime(Date.from(T0.plusSeconds(3601)))), Reason.LIFETIME);
        rejected(token(google, "uid-1", T0, b -> b.issueTime(Date.from(T0)).expirationTime(Date.from(T0.minusSeconds(1)))), Reason.LIFETIME);
        rejected(token(google, "uid-1", T0, b -> b.expirationTime(null)), Reason.MALFORMED);
        rejected(token(google, "uid-1", T0, b -> b.issueTime(null)), Reason.MALFORMED);
    }

    @Test
    void skewIsBoundedAtBothEdges() {
        assertThatThrownBy(() -> new FirebaseTokenVerifier(PROJECT, source(fetcher), clock, Duration.ofSeconds(301))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new FirebaseTokenVerifier(PROJECT, source(fetcher), clock, Duration.ofSeconds(-1))).isInstanceOf(IllegalStateException.class);
        FirebaseTokenVerifier strict = new FirebaseTokenVerifier(PROJECT, source(fetcher), clock, Duration.ZERO);
        String t = token(google, "uid-1", T0, null);
        clock.set(T0.plusSeconds(3590));
        assertThatThrownBy(() -> strict.verify(t)).isInstanceOfSatisfying(IdentityException.class, e -> assertThat(e.reason()).isEqualTo(Reason.EXPIRED));
    }

    @Test
    void replayIsBoundedByExpiryNotByUse() {
        // Documented residual R1: a bearer token may be presented many times until it expires; after that it is dead for good.
        String t = token(google, "uid-1", T0, null);
        for (int i = 0; i < 3; i++) assertThat(verifier.verify(t).subject()).isEqualTo("uid-1");
        clock.set(T0.plusSeconds(3600 + 61));
        rejected(t, Reason.EXPIRED);
    }

    // ---- M7: malformed -------------------------------------------------------------------------------------------------------------------

    @Test
    void oversizedAndMalformedTokensAreRejected() {
        for (String bad : new String[] {null, "", "a", "a.b", "a.b.c.d", "....", "not a token", "a.b.c", token(google, "u", T0, null) + ".x"})
            assertThatThrownBy(() -> verifier.verify(bad)).isInstanceOf(IdentityException.class);
        String huge = token(google, "uid-1", T0, b -> b.claim("pad", "x".repeat(9000)));
        rejected(huge, Reason.MALFORMED);
        assertThat(fetcher.calls).isZero();
    }

    // ---- M8-M10: key source --------------------------------------------------------------------------------------------------------------

    @Test
    void keysAreCachedAndRotationIsPickedUp() {
        verifier.verify(token(google, "u", T0, null));
        verifier.verify(token(google, "u", T0, null));
        assertThat(fetcher.calls).isEqualTo(1);
        fetcher.body = jwks(rotated); // the provider rotated: old key gone
        clock.plusSeconds(3601);
        assertThat(verifier.verify(token(rotated, "u", clock.instant(), null)).subject()).isEqualTo("u");
        rejected(token(google, "u", clock.instant(), null), Reason.KEY);
    }

    @Test
    void unknownKidDoesNotRefetchWithinTheMinimumInterval() {
        verifier.verify(token(google, "u", T0, null));
        for (int i = 0; i < 50; i++) rejected(token(attacker, "kid-random-" + i, "u", T0, null), Reason.KEY);
        assertThat(fetcher.calls).as("a flood of unknown kids costs at most one extra fetch per interval").isEqualTo(1);
        clock.plusSeconds(60);
        rejected(token(attacker, "kid-random-x", "u", clock.instant(), null), Reason.KEY);
        rejected(token(attacker, "kid-random-y", "u", clock.instant(), null), Reason.KEY);
        assertThat(fetcher.calls).isEqualTo(2);
    }

    @Test
    void fetchFailureServesLastGoodKeysThenFailsClosed() {
        verifier.verify(token(google, "u", T0, null));
        fetcher.fail = true;
        clock.set(T0.plus(Duration.ofHours(23)));
        assertThat(verifier.verify(token(google, "u", clock.instant(), null)).subject()).as("last good keys within max-stale").isEqualTo("u");
        clock.set(T0.plus(Duration.ofHours(24)));
        rejected(token(google, "u", clock.instant(), null), Reason.KEYS_UNAVAILABLE);
        // never fetched at all: closed from the first request
        FakeFetcher down = new FakeFetcher(null);
        down.fail = true;
        FirebaseTokenVerifier cold = new FirebaseTokenVerifier(PROJECT, source(down), clock, Duration.ofSeconds(60));
        assertThatThrownBy(() -> cold.verify(token(google, "u", clock.instant(), null))).isInstanceOfSatisfying(IdentityException.class, e -> assertThat(e.reason()).isEqualTo(Reason.KEYS_UNAVAILABLE));
    }

    @Test
    void garbageResponseDoesNotReplaceGoodKeys() {
        verifier.verify(token(google, "u", T0, null));
        for (String garbage : List.of("<html>maintenance</html>", "{\"keys\":[]}", "{}", jwks(newKey("weak", 1024)), "x".repeat(70_000),
                "{\"keys\":[{\"kty\":\"oct\",\"kid\":\"" + google.kid() + "\",\"k\":\"c2VjcmV0c2VjcmV0c2VjcmV0c2VjcmV0c2VjcmV0c2VjcmV0\"}]}")) {
            fetcher.body = garbage;
            clock.plusSeconds(3601);
            assertThat(verifier.verify(token(google, "u", clock.instant(), null)).subject()).as("still the last good key after: %s", garbage.substring(0, Math.min(30, garbage.length()))).isEqualTo("u");
        }
    }

    @Test
    void jwksUriMustBeHttpsOnAnAllowedHost() {
        for (String uri : List.of("http://www.googleapis.com/x", "https://evil.example/jwks.json", "https://www.googleapis.com.evil.example/x", "https://user@www.googleapis.com/x",
                "file:///etc/passwd", "https://169.254.169.254/latest"))
            assertThatThrownBy(() -> new CachingJwksSource(fetcher, URI.create(uri), IdentityBridgeFactory.JWKS_HOSTS, clock, Duration.ofHours(1), Duration.ofSeconds(60), Duration.ofHours(24)))
                    .as(uri).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> IdentityBridgeFactory.firebaseVerifier(PROJECT, "https://evil.example/jwks.json", IdentityProperties.defaults(), fetcher, clock)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> IdentityBridgeFactory.firebaseVerifier(PROJECT, " ", IdentityProperties.defaults(), fetcher, clock)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void claimModeDecoderAlsoRefusesAForeignJwksHost() {
        // finding F3: the Spring decoder of claim mode (D230) had no allow-list; a mistyped or hostile URI is now a startup failure
        for (String uri : new String[] {null, "", "http://www.googleapis.com/x", "https://evil.example/jwks.json", "https://www.googleapis.com.evil.example/x", "https://user@www.googleapis.com/x",
                "file:///etc/passwd", "https://169.254.169.254/latest", "not a uri"})
            assertThatThrownBy(() -> com.opeshealth.platform.infrastructure.security.FirebaseTokens.decoder(PROJECT, uri, clock)).as(String.valueOf(uri)).isInstanceOf(IllegalStateException.class);
        assertThatCode(() -> com.opeshealth.platform.infrastructure.security.FirebaseTokens.decoder(PROJECT, SecurityProperties.FIREBASE_JWKS, clock)).as("building the decoder fetches nothing").doesNotThrowAnyException();
    }

    // ---- M32/M33/M34: configuration ------------------------------------------------------------------------------------------------------

    @Test
    void permitAllCannotStartUnderAProductionProfile() {
        SecurityProperties permitAll = new SecurityProperties("disabled", false, null, "production"), unset = new SecurityProperties(null, false, null, null);
        for (String profile : List.of("prod", "PROD", "production", "staging"))
            for (SecurityProperties p : List.of(permitAll, unset, new SecurityProperties("Firebase", false, null, null), new SecurityProperties("Keycloak ", false, null, null)))
                assertThatThrownBy(() -> ProductionSecurityGuard.check(p, "other", profile)).isInstanceOf(IllegalStateException.class).hasMessageContaining("permit-all");
        assertThatCode(() -> ProductionSecurityGuard.check(new SecurityProperties("keycloak", false, null, "production"), "prod")).doesNotThrowAnyException();
        assertThatCode(() -> ProductionSecurityGuard.check(new SecurityProperties("firebase", false, null, "production"), "prod")).as("firebase (D230) is a verified-bearer mode").doesNotThrowAnyException();
        assertThatCode(() -> ProductionSecurityGuard.check(permitAll)).as("no profile (local demo): unchanged legacy behaviour").doesNotThrowAnyException();
        assertThatCode(() -> ProductionSecurityGuard.check(permitAll, "local")).doesNotThrowAnyException();
        assertThatThrownBy(() -> ProductionSecurityGuard.check(new SecurityProperties("keycloak", true, null, "production"), "prod")).isInstanceOf(IllegalStateException.class);
    }

    private static IdentityProperties props(String claimSource, boolean exchange) {
        return new IdentityProperties(claimSource, null, null, null, null, null, new IdentityProperties.Exchange(exchange, null, null), null);
    }

    @Test
    void unknownClaimSourceFailsStartup() {
        for (String cs : List.of("header", "none", "Membership", "token,membership", "permit-all"))
            for (boolean firebase : new boolean[] {true, false})
                assertThatThrownBy(() -> IdentityBridgeFactory.validate(props(cs, false), firebase)).as(cs).isInstanceOf(IllegalStateException.class);
        // the exchange verifies Firebase tokens: it cannot be switched on under another mode
        assertThatThrownBy(() -> IdentityBridgeFactory.validate(props(null, true), false)).isInstanceOf(IllegalStateException.class).hasMessageContaining("mode=firebase");
        assertThatCode(() -> IdentityBridgeFactory.validate(props(null, true), true)).doesNotThrowAnyException();
        assertThatCode(() -> IdentityBridgeFactory.validate(props("membership", false), false)).doesNotThrowAnyException();
        assertThatCode(() -> IdentityBridgeFactory.validate(IdentityProperties.defaults(), false)).doesNotThrowAnyException();
        assertThat(IdentityProperties.defaults().membershipClaims()).as("the shipped default stays the signed-claim path of main").isFalse();
        assertThat(IdentityProperties.defaults().exchangeEnabled()).isFalse();
        // owner decision: queued offline work of a suspended user is accepted by default; the switch takes exactly two values
        assertThat(IdentityBridgeFactory.policy(IdentityProperties.defaults()).acceptSuspendedOfflineSync()).isTrue();
        IdentityProperties refuse = new IdentityProperties(null, null, null, null, null, null, null, "refuse");
        assertThat(IdentityBridgeFactory.policy(refuse).acceptSuspendedOfflineSync()).isFalse();
        for (String bad : List.of("always", "true", "Accept "))
            assertThatThrownBy(() -> IdentityBridgeFactory.validate(new IdentityProperties(null, null, null, null, null, null, null, bad + "x"), true)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void membershipBridgeWithoutProjectIdFailsStartup() {
        for (String project : new String[] {null, "", " ", "UPPER", "a", "has space", "https://securetoken.google.com/x"})
            assertThatThrownBy(() -> IdentityBridgeFactory.firebaseVerifier(project, SecurityProperties.FIREBASE_JWKS, IdentityProperties.defaults(), fetcher, clock)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> IdentityBridgeFactory.firebaseVerifier(PROJECT, SecurityProperties.FIREBASE_JWKS, IdentityProperties.defaults(), null, clock)).as("no fetcher").isInstanceOf(IllegalStateException.class);
        assertThat(IdentityBridgeFactory.firebaseVerifier(PROJECT, SecurityProperties.FIREBASE_JWKS, IdentityProperties.defaults(), fetcher, clock).issuer()).isEqualTo(ISSUER);
        assertThat(URI.create(SecurityProperties.FIREBASE_JWKS)).as("the JWKS default of D230 is on the allow-list").isEqualTo(JWKS_URI);
    }

    @Test
    void policyNeverUnblocksDeprovisionedTenantsOrGrantsPlatformRoles() {
        assertThatThrownBy(() -> new IdentityPolicy(Set.of("suspended"), null, null)).isInstanceOf(IllegalArgumentException.class);
        for (String r : List.of("saas_admin", "platform_admin", "root"))
            assertThatThrownBy(() -> new IdentityPolicy(null, null, Set.of("admin", r))).as(r).isInstanceOf(IllegalArgumentException.class);
        assertThat(IdentityPolicy.defaults().grantableRoles()).containsExactlyInAnyOrder("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "hr_payroll", "accountant", "pharmacy_assistant");   // feat/rbac-tightening: + ward_nurse (+ pharmacy_assistant, feat/workspaces); D760 (intentional contract change): + the five desk roles; never saas_admin, patient, fhir_partner, research_officer
    }

    // ---- option B: backend token ---------------------------------------------------------------------------------------------------------

    private static final String SECRET = "synthetic-exchange-secret-0123456789abcdef";

    @Test
    void exchangeSecretMustBeStrong() {
        assertThatThrownBy(() -> new BackendTokenService(null, clock, Duration.ofMinutes(5))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new BackendTokenService("short-secret", clock, Duration.ofMinutes(5))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new BackendTokenService(SECRET, clock, Duration.ofHours(1))).as("lifetime capped at 15 min").isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new BackendTokenService(SECRET, clock, Duration.ofSeconds(1))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void backendTokenRoundTripCarriesNoRolesAndExpires() throws Exception {
        BackendTokenService svc = new BackendTokenService(SECRET, clock, Duration.ofMinutes(5));
        var issued = svc.issue(new ExternalIdentity(ISSUER, "uid-1", true, Map.of()), new Membership("ten_a", "active", Set.of("admin"), Set.of("*"), null, 7));
        assertThat(issued.expiresInSeconds()).isEqualTo(300);
        JWTClaimsSet raw = SignedJWT.parse(issued.token()).getJWTClaimsSet();
        assertThat(raw.getClaims().keySet()).as("no role, facility or personal claim inside").containsExactlyInAnyOrder("iss", "aud", "sub", "jti", "iat", "exp", "uis", "tenant_id", "mver", "mfa");
        ExternalIdentity id = svc.verify(issued.token());
        assertThat(id.issuer()).isEqualTo(ISSUER);
        assertThat(id.subject()).isEqualTo("uid-1");
        assertThat(id.secondFactor()).isTrue();
        assertThat(id.claims()).containsEntry("tenant_id", "ten_a").containsEntry("mver", 7L);
        clock.plusSeconds(300);
        assertThatThrownBy(() -> svc.verify(issued.token())).isInstanceOfSatisfying(IdentityException.class, e -> assertThat(e.reason()).isEqualTo(Reason.EXPIRED));
    }

    @Test
    void backendTokenRejectsForgeryAndConfusion() throws Exception {
        BackendTokenService svc = new BackendTokenService(SECRET, clock, Duration.ofMinutes(5));
        Membership m = new Membership("ten_a", "active", Set.of("admin"), Set.of("*"), null, 1);
        String good = svc.issue(new ExternalIdentity(ISSUER, "uid-1", false, Map.of()), m).token();
        // another deployment's secret
        String other = new BackendTokenService("another-synthetic-secret-0123456789abcdef", clock, Duration.ofMinutes(5)).issue(new ExternalIdentity(ISSUER, "uid-1", false, Map.of()), m).token();
        assertThatThrownBy(() -> svc.verify(other)).isInstanceOfSatisfying(IdentityException.class, e -> assertThat(e.reason()).isEqualTo(Reason.SIGNATURE));
        // payload swapped
        String[] p = good.split("\\.");
        assertThatThrownBy(() -> svc.verify(p[0] + "." + b64("{\"iss\":\"opes-identity-bridge\",\"aud\":\"opes-api\",\"sub\":\"uid-1\",\"tenant_id\":\"ten_b\"}") + "." + p[2])).isInstanceOf(IdentityException.class);
        // a Firebase ID token is not a backend token, and a backend token is not a Firebase token (no cross-acceptance)
        assertThatThrownBy(() -> svc.verify(token(google, "uid-1", T0, null))).isInstanceOfSatisfying(IdentityException.class, e -> assertThat(e.reason()).isEqualTo(Reason.ALGORITHM));
        rejected(good, Reason.ALGORITHM);
        // right secret and algorithm but not our token type (e.g. a step-up or webhook HMAC token reused)
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(BackendTokenService.ISSUER).audience(BackendTokenService.AUDIENCE).subject("uid-1").issueTime(Date.from(T0))
                .expirationTime(Date.from(T0.plusSeconds(60))).claim("uis", ISSUER).claim("tenant_id", "ten_b").claim("mver", 1).build();
        SignedJWT untyped = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).build(), claims);
        untyped.sign(new MACSigner(SECRET));
        assertThatThrownBy(() -> svc.verify(untyped.serialize())).isInstanceOfSatisfying(IdentityException.class, e -> assertThat(e.reason()).isEqualTo(Reason.ALGORITHM));
        // alg none
        assertThatThrownBy(() -> svc.verify(b64("{\"alg\":\"none\",\"typ\":\"opes-at+jwt\"}") + "." + p[1] + ".")).isInstanceOf(IdentityException.class);
        // wrong audience / issuer, correctly signed and typed
        for (JWTClaimsSet c : List.of(new JWTClaimsSet.Builder(claims).audience("other-api").build(), new JWTClaimsSet.Builder(claims).issuer("someone-else").build(),
                new JWTClaimsSet.Builder(claims).expirationTime(Date.from(T0.plus(Duration.ofDays(1)))).build(), new JWTClaimsSet.Builder(claims).claim("tenant_id", null).build())) {
            SignedJWT j = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(BackendTokenService.TYPE).build(), c);
            j.sign(new MACSigner(SECRET));
            assertThatThrownBy(() -> svc.verify(j.serialize())).isInstanceOf(IdentityException.class);
        }
    }

    // ---- option C: signed claims (Keycloak) ----------------------------------------------------------------------------------------------

    private static Jwt keycloakJwt(Map<String, Object> claims) {
        Jwt.Builder b = Jwt.withTokenValue("t").header("alg", "RS256").subject("kc-user-1").issuer("https://keycloak.example/realms/opes");
        claims.forEach(b::claim);
        return b.build();
    }

    @Test
    void missingTenantClaimFailsClosed() {
        BrokeredJwtMapper mapper = new BrokeredJwtMapper(new SignedClaimMapper(IdentityPolicy.defaults()));
        for (Map<String, Object> claims : List.<Map<String, Object>>of(Map.of("realm_access", Map.of("roles", List.of("admin"))), Map.of("tenant_id", ""), Map.of("tenant_id", "  "),
                Map.of("tenant_id", List.of("ten_a")), Map.of("tenant_id", 7), Map.of("tenantId", "ten_a")))
            assertThatThrownBy(() -> mapper.toContext(keycloakJwt(claims))).isInstanceOfSatisfying(IdentityException.class, e -> assertThat(e.reason()).isEqualTo(Reason.NO_TENANT_CLAIM));
    }

    @Test
    void signedClaimMapperMatchesTheKeycloakConverter() {
        BrokeredJwtMapper mapper = new BrokeredJwtMapper(new SignedClaimMapper(IdentityPolicy.defaults()));
        for (Map<String, Object> claims : List.<Map<String, Object>>of(
                Map.of("tenant_id", "ten_a", "realm_access", Map.of("roles", List.of("clinician", "root", "platform_admin")), "allowed_facility_ids", List.of("f1"), "amr", List.of("otp")),
                Map.of("tenant_id", "ten_a", "realm_access", Map.of("roles", List.of("patient")), "amr", List.of("otp")),
                Map.of("tenant_id", "ten_b", "realm_access", Map.of("roles", List.of("admin", "saas_admin"))),
                Map.of("tenant_id", "ten_b"))) {
            Jwt jwt = keycloakJwt(claims);
            assertThat(mapper.toContext(jwt)).isEqualTo(KeycloakJwtConverter.toContext(jwt));
        }
    }

    @Test
    void platformAdminCanBeRestrictedToThePlatformTenant() {
        Jwt tenantRealm = keycloakJwt(Map.of("tenant_id", "ten_clinic", "realm_access", Map.of("roles", List.of("admin", "platform_admin")), "amr", List.of("otp")));
        Jwt platformRealm = keycloakJwt(Map.of("tenant_id", "ten_platform", "realm_access", Map.of("roles", List.of("platform_admin")), "amr", List.of("otp")));
        // default (D200, unchanged): the converter keeps the realm role wherever it comes from, without an MFA flag
        assertThat(KeycloakJwtConverter.toContext(tenantRealm).roles()).containsExactlyInAnyOrder("admin", "platform_admin");
        assertThat(KeycloakJwtConverter.toContext(platformRealm).mfaVerified()).isFalse();
        BrokeredJwtMapper unrestricted = new BrokeredJwtMapper(new SignedClaimMapper(IdentityPolicy.defaults()));
        assertThat(unrestricted.toContext(tenantRealm)).isEqualTo(KeycloakJwtConverter.toContext(tenantRealm));
        assertThat(unrestricted.toContext(platformRealm)).isEqualTo(KeycloakJwtConverter.toContext(platformRealm));
        // hardening (owner names the platform tenant): a clinic realm that hands out the role gains nothing
        IdentityPolicy policy = new IdentityPolicy(null, "ten_platform", null);
        BrokeredJwtMapper restricted = new BrokeredJwtMapper(new SignedClaimMapper(policy));
        assertThat(restricted.toContext(platformRealm).roles()).containsExactly("platform_admin");
        assertThat(restricted.toContext(tenantRealm).roles()).containsExactly("admin");
        assertThat(policy.signedRoles("ten_clinic", List.of("platform_admin", "clinician", "made_up"))).containsExactly("clinician");
        // membership-sourced roles are stricter: unset = nobody
        assertThat(IdentityPolicy.defaults().membershipRoles("ten_platform", List.of("platform_admin", "admin"))).containsExactly("admin");
        assertThat(policy.membershipRoles("ten_platform", List.of("platform_admin", "admin"))).containsExactlyInAnyOrder("admin", "platform_admin");
        assertThat(policy.membershipRoles("ten_clinic", List.of("platform_admin", "admin"))).containsExactly("admin");
        assertThat(IdentityPolicy.anyStaff(Set.of("platform_admin"))).as("no MFA flag for platform_admin until its policy is decided (D200)").isFalse();
    }
}
