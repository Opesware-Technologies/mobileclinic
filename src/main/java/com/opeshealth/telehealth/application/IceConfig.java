package com.opeshealth.telehealth.application;

import com.opeshealth.platform.application.SecretReferences;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * STUN / TURN server list handed to a joining participant. URLs come from configuration only (STUN RFC 8489, TURN RFC 8656; URI schemes stun/stuns
 * RFC 7064 and turn/turns RFC 7065). TURN credentials are time-limited and derived per participant with the de-facto "TURN REST API" scheme
 * (draft-uberti-behave-turn-rest, as implemented by coturn {@code use-auth-secret}): username = "expiryEpochSeconds:participantId",
 * credential = Base64(HMAC-SHA1(sharedSecret, username)). The shared secret is read from a SECRET REFERENCE at the time of use and is never in the repository
 * or in a response. With no TURN secret configured the TURN servers are omitted (fail closed) and only STUN is offered.
 */
public class IceConfig {
    public record IceServer(List<String> urls, String username, String credential) {}

    private final List<String> stun, turn;
    private final String secretRef;
    private final long ttlSeconds;
    private final Function<String, Optional<String>> resolver;

    public IceConfig(List<String> stunUrls, List<String> turnUrls, String turnSecretRef, long turnTtlSeconds) {
        this(stunUrls, turnUrls, turnSecretRef, turnTtlSeconds, SecretReferences::resolve);
    }

    public IceConfig(List<String> stunUrls, List<String> turnUrls, String turnSecretRef, long turnTtlSeconds, Function<String, Optional<String>> resolver) {
        this.stun = clean(stunUrls, "stun:", "stuns:");
        this.turn = clean(turnUrls, "turn:", "turns:");
        this.secretRef = turnSecretRef;
        this.ttlSeconds = turnTtlSeconds <= 0 ? 600 : Math.min(turnTtlSeconds, 3600);
        this.resolver = resolver;
    }

    private static List<String> clean(List<String> urls, String... schemes) {
        List<String> out = new ArrayList<>();
        if (urls != null) for (String u : urls) {
            if (u == null || u.isBlank()) continue;
            String v = u.trim();
            boolean ok = false;
            for (String s : schemes) ok |= v.startsWith(s);
            if (!ok) throw new IllegalArgumentException("ICE server URL must start with " + String.join(" or ", schemes));
            out.add(v);
        }
        return List.copyOf(out);
    }

    public List<IceServer> serversFor(String participantId, Instant now) {
        List<IceServer> out = new ArrayList<>();
        if (!stun.isEmpty()) out.add(new IceServer(stun, null, null));
        if (!turn.isEmpty()) {
            Optional<String> secret = resolver.apply(secretRef);
            if (secret.isPresent()) {
                String user = (now.getEpochSecond() + ttlSeconds) + ":" + participantId;
                out.add(new IceServer(turn, user, hmacSha1(secret.get(), user)));
            }
        }
        return out;
    }

    public static String hmacSha1(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return Base64.getEncoder().encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
