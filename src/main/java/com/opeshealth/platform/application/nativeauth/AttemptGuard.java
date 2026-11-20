package com.opeshealth.platform.application.nativeauth;

import com.opeshealth.platform.application.ratelimit.RateLimiter;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Abuse controls of the public sign-in routes: a token bucket per client address and per identifier (platform RateLimiter), progressive delays after
 * each failure (base x 2^(n-1), capped) and a lockout after {@code failuresBeforeLock} failures in the window, aligned with the realm's brute-force
 * detection (failureFactor 5), which keeps counting independently in Keycloak. Keys are SHA-256 hashes, never the identifier itself.
 */
public final class AttemptGuard {
    public record Limits(int perAddressPerMinute, int perIdentifierPerWindow, int failuresBeforeLock, long windowSeconds, long baseDelayMillis, long maxDelayMillis) {
        public static Limits defaults() { return new Limits(30, 10, 5, 900, 250, 4000); }
    }

    public interface Sleeper { void sleep(long millis); }

    private record Failures(int count, long firstMillis) {}

    private final Limits limits;
    private final Clock clock;
    private final Sleeper sleeper;
    private final RateLimiter perAddress;
    private final RateLimiter perIdentifier;
    private final Map<String, Failures> failures = new ConcurrentHashMap<>();

    public AttemptGuard(Limits limits, Clock clock, Sleeper sleeper) {
        this.limits = limits;
        this.clock = clock;
        this.sleeper = sleeper;
        this.perAddress = new RateLimiter("native-auth-address", RateLimiter.Config.of(limits.perAddressPerMinute(), 60), clock);
        this.perIdentifier = new RateLimiter("native-auth-identifier", RateLimiter.Config.of(limits.perIdentifierPerWindow(), limits.windowSeconds()), clock);
    }

    public void address(String address) {
        long w = perAddress.tryAcquire(address == null ? "unknown" : address);
        if (w > 0) throw NativeAuthException.rateLimited(w);
    }

    public void identifier(String key) {
        long w = perIdentifier.tryAcquire(key);
        if (w > 0) throw NativeAuthException.rateLimited(w);
    }

    /** Throws 429 locked while the identifier has too many recent failures. */
    public void checkNotLocked(String key) {
        Failures f = current(key);
        if (f != null && f.count() >= limits.failuresBeforeLock())
            throw NativeAuthException.locked((f.firstMillis() + limits.windowSeconds() * 1000 - clock.millis()) / 1000 + 1);
    }

    /** Records a failure and waits the progressive delay. */
    public void failure(String key) {
        long now = clock.millis();
        Failures f = failures.compute(key, (k, old) -> {
            Failures c = old == null || now - old.firstMillis() > limits.windowSeconds() * 1000 ? new Failures(0, now) : old;
            return new Failures(c.count() + 1, c.firstMillis());
        });
        if (failures.size() > 50_000) failures.clear();
        long delay = Math.min(limits.maxDelayMillis(), limits.baseDelayMillis() << Math.min(10, f.count() - 1));
        if (delay > 0) sleeper.sleep(delay);
    }

    public void success(String key) { failures.remove(key); }

    private Failures current(String key) {
        Failures f = failures.get(key);
        if (f != null && clock.millis() - f.firstMillis() > limits.windowSeconds() * 1000) { failures.remove(key, f); return null; }
        return f;
    }
}
