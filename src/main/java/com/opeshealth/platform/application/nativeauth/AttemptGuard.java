package com.opeshealth.platform.application.nativeauth;

import com.opeshealth.platform.application.ratelimit.RateLimiter;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Abuse controls of the public sign-in routes: a token bucket per client address and per identifier (platform RateLimiter), progressive delays after
 * each failure (base x 2^(n-1), capped) and a lockout after {@code failuresBeforeLock} failures in the window, aligned with the realm's brute-force
 * detection (failureFactor 5), which keeps counting independently in Keycloak. Keys are HMACs, never the identifier itself.
 *
 * <p>Counters of RESOLVED accounts are kept by the caller in Postgres (platform.native_auth_failure, keyed on the Keycloak subject) and evaluated with
 * {@link #checkLocked(int, long)} / {@link #delay(int)}; the in-memory map only holds counters of identifiers that match no account (and passkey flows),
 * where wiping it protects nobody's account.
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
        if (f != null) checkLocked(f.count(), f.firstMillis());
    }

    /** Throws 429 locked when {@code count} failures since {@code firstMillis} reach the limit and the window is still open. */
    public void checkLocked(int count, long firstMillis) {
        long end = firstMillis + limits.windowSeconds() * 1000;
        if (count >= limits.failuresBeforeLock() && clock.millis() <= end) throw NativeAuthException.locked((end - clock.millis()) / 1000 + 1);
    }

    /** Waits the progressive delay of the {@code count}-th failure. */
    public void delay(int count) {
        long d = Math.min(limits.maxDelayMillis(), limits.baseDelayMillis() << Math.min(10, Math.max(0, count - 1)));
        if (d > 0) sleeper.sleep(d);
    }

    public long windowSeconds() { return limits.windowSeconds(); }

    /** Records a failure and waits the progressive delay. */
    public void failure(String key) {
        long now = clock.millis();
        Failures f = failures.compute(key, (k, old) -> {
            Failures c = old == null || now - old.firstMillis() > limits.windowSeconds() * 1000 ? new Failures(0, now) : old;
            return new Failures(c.count() + 1, c.firstMillis());
        });
        if (failures.size() > 50_000) failures.clear();   // unknown identifiers only: resolved accounts are counted in Postgres
        delay(f.count());
    }

    public void success(String key) { failures.remove(key); }

    private Failures current(String key) {
        Failures f = failures.get(key);
        if (f != null && clock.millis() - f.firstMillis() > limits.windowSeconds() * 1000) { failures.remove(key, f); return null; }
        return f;
    }
}
