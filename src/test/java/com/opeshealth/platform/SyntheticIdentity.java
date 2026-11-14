package com.opeshealth.platform;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.opeshealth.platform.application.identity.JwksFetcher;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Test-only identity provider. Every key is generated at run time and thrown away: no real key, token or project exists here, and the
 * JWKS is served by an in-memory fake of the fetcher port, so no test makes a network call.
 */
final class SyntheticIdentity {
    static final String PROJECT = "synthetic-test-project";
    static final String ISSUER = "https://securetoken.google.com/" + PROJECT;
    static final URI JWKS_URI = URI.create("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com");
    static final Instant T0 = Instant.parse("2026-11-14T10:00:00Z");

    private SyntheticIdentity() {}

    record Key(String kid, RSAPublicKey pub, RSAPrivateKey priv) {
        RSAKey jwk() { return new RSAKey.Builder(pub).keyID(kid).keyUse(KeyUse.SIGNATURE).algorithm(JWSAlgorithm.RS256).build(); }
    }

    static Key newKey(String kid) { return newKey(kid, 2048); }

    static Key newKey(String kid, int bits) {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(bits);
            KeyPair p = g.generateKeyPair();
            return new Key(kid, (RSAPublicKey) p.getPublic(), (RSAPrivateKey) p.getPrivate());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String jwks(Key... keys) {
        List<com.nimbusds.jose.jwk.JWK> l = new ArrayList<>();
        for (Key k : keys) l.add(k.jwk());
        return new JWKSet(l).toString();
    }

    /** A well-formed Firebase ID token for {@code sub}, issued at {@code now}; {@code tweak} edits the claims before signing. */
    static String token(Key key, String sub, Instant now, Consumer<JWTClaimsSet.Builder> tweak) { return token(key, key.kid(), sub, now, tweak); }

    static String token(Key signer, String kid, String sub, Instant now, Consumer<JWTClaimsSet.Builder> tweak) {
        JWTClaimsSet.Builder b = new JWTClaimsSet.Builder().issuer(ISSUER).audience(PROJECT).subject(sub).issueTime(Date.from(now.minusSeconds(10)))
                .expirationTime(Date.from(now.plusSeconds(3590))).claim("auth_time", now.minusSeconds(600).getEpochSecond()).claim("user_id", sub)
                .claim("firebase", Map.of("sign_in_provider", "google.com"));
        if (tweak != null) tweak.accept(b);
        return sign(signer, new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(kid).build(), b.build());
    }

    static String sign(Key signer, JWSHeader header, JWTClaimsSet claims) {
        try {
            SignedJWT jwt = new SignedJWT(header, claims);
            jwt.sign(new RSASSASigner(signer.priv()));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String b64(String json) { return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8)); }

    /** Fake of the only network port. Counts calls; can be switched to fail or to answer garbage. */
    static final class FakeFetcher implements JwksFetcher {
        volatile String body;
        volatile boolean fail;
        int calls;
        URI lastUri;

        FakeFetcher(String body) { this.body = body; }

        @Override
        public synchronized String fetch(URI uri) {
            calls++;
            lastUri = uri;
            if (fail) throw new IllegalStateException("synthetic outage");
            return body;
        }
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) { this.now = now; }

        void set(Instant t) { now = t; }

        void plusSeconds(long s) { now = now.plusSeconds(s); }

        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
