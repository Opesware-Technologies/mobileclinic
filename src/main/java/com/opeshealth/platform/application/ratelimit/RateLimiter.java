package com.opeshealth.platform.application.ratelimit;

import java.time.Clock;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Generic in-memory token bucket per key (shared rate-limit component). Each key holds at most {@code capacity} tokens and regains them at
 * {@code capacity} per {@code windowSeconds}; one call takes one token. Keys are opaque (callers pass ids or hashes, never PHI) and the map is bounded:
 * when it grows past {@code maxKeys}, full (idle) buckets are dropped first, then the map is cleared (fail-open for memory, never for the current call).
 *
 * <p>Scope: per application instance. With N instances the effective limit is at most N x capacity; limits that must hold across instances (money,
 * provider prompts) are enforced in the database by their own module (see revenue_cycle CollectionService quotas).
 */
public final class RateLimiter {
    /** Config of one limiter. {@code capacity} requests per {@code windowSeconds}; both must be positive. */
    public record Config(int capacity, long windowSeconds, int maxKeys) {
        public Config {
            if (capacity < 1) throw new IllegalArgumentException("capacity must be >= 1");
            if (windowSeconds < 1) throw new IllegalArgumentException("windowSeconds must be >= 1");
            if (maxKeys < 1) maxKeys = 10_000;
        }
        public static Config of(int capacity, long windowSeconds) { return new Config(capacity, windowSeconds, 10_000); }
    }

    private static final class Bucket {
        double tokens;
        long lastNanos;
        Bucket(double tokens, long at) { this.tokens = tokens; this.lastNanos = at; }
    }

    private final String name;
    private final Config config;
    private final Clock clock;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public RateLimiter(String name, Config config, Clock clock) { this.name = name; this.config = config; this.clock = clock; }

    public String name() { return name; }
    public Config config() { return config; }

    private long nowNanos() { return clock.millis() * 1_000_000L; }

    private double ratePerNano() { return config.capacity() / (config.windowSeconds() * 1_000_000_000d); }

    /** Takes one token for {@code key}. @return 0 when allowed, otherwise the seconds to wait before the next token (>= 1); nothing is taken then. */
    public long tryAcquire(String key) {
        if (key == null) key = "";
        long now = nowNanos();
        if (buckets.size() >= config.maxKeys() && !buckets.containsKey(key)) evict(now);
        Bucket b = buckets.computeIfAbsent(key, k -> new Bucket(config.capacity(), now));
        synchronized (b) {
            refill(b, now);
            if (b.tokens >= 1d) { b.tokens -= 1d; return 0; }
            double missing = 1d - b.tokens;
            return Math.max(1L, (long) Math.ceil(missing / ratePerNano() / 1_000_000_000d));
        }
    }

    /** Like {@link #tryAcquire} but throws {@link RateLimitedException} when the key is over its limit. */
    public void acquireOrThrow(String key) {
        long wait = tryAcquire(key);
        if (wait > 0) throw new RateLimitedException(name, wait);
    }

    private void refill(Bucket b, long now) {
        long dt = Math.max(0, now - b.lastNanos);
        b.tokens = Math.min(config.capacity(), b.tokens + dt * ratePerNano());
        b.lastNanos = now;
    }

    private void evict(long now) {
        for (Iterator<Map.Entry<String, Bucket>> it = buckets.entrySet().iterator(); it.hasNext(); ) {
            Bucket b = it.next().getValue();
            synchronized (b) { refill(b, now); if (b.tokens >= config.capacity()) it.remove(); }
        }
        if (buckets.size() >= config.maxKeys()) buckets.clear();
    }

    int size() { return buckets.size(); }
}
