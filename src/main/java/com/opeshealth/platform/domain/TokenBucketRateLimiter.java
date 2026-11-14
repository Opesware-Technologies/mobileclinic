package com.opeshealth.platform.domain;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Token bucket per bucket key (a key id or a tenant id), driven by an injectable {@link Clock} so tests can use a fake clock.
 * Capacity = the per-minute limit (a burst of up to one minute's allowance), refilled continuously at limit/60 per second.
 * In-memory and per instance; a shared store (Redis) is the planned replacement for multi-instance deployments.
 */
public final class TokenBucketRateLimiter {
    public record Decision(boolean allowed, long retryAfterSeconds) {}

    private static final class Bucket {
        double tokens;
        long lastMillis;
        int limit;
    }

    private static final int SWEEP_ABOVE = 10_000;
    private static final long IDLE_MILLIS = 600_000;
    private final Clock clock;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public TokenBucketRateLimiter(Clock clock) { this.clock = clock; }

    public Decision tryAcquire(String bucketKey, int perMinute) {
        if (perMinute < 1) throw new IllegalArgumentException("limit must be positive");
        long now = clock.millis();
        if (buckets.size() > SWEEP_ABOVE) buckets.values().removeIf(b -> now - b.lastMillis > IDLE_MILLIS);
        Bucket b = buckets.computeIfAbsent(bucketKey, k -> {
            Bucket n = new Bucket();
            n.tokens = perMinute;
            n.lastMillis = now;
            n.limit = perMinute;
            return n;
        });
        synchronized (b) {
            b.limit = perMinute;
            double elapsedSeconds = Math.max(0, now - b.lastMillis) / 1000.0;
            b.tokens = Math.min(perMinute, b.tokens + elapsedSeconds * perMinute / 60.0);
            b.lastMillis = now;
            if (b.tokens >= 1.0 - 1e-9) {
                b.tokens -= 1.0;
                return new Decision(true, 0);
            }
            double missing = 1.0 - b.tokens;
            long wait = (long) Math.ceil(missing / (perMinute / 60.0) - 1e-9);
            return new Decision(false, Math.max(1, wait));
        }
    }

    /** Returns one token (used when a later check rejected a request this bucket had already admitted). */
    public void refund(String bucketKey) {
        Bucket b = buckets.get(bucketKey);
        if (b == null) return;
        synchronized (b) { b.tokens = Math.min(b.limit, b.tokens + 1.0); }
    }
}
