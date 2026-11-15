package com.opeshealth.platform.infrastructure.hardening;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Failed-authentication throttle for one kind of key (client address, or presented credential). Fixed window: when a key reaches {@code maxFailures}
 * inside {@code window} it is locked for {@code lockout}. Memory is bounded: at most {@code maxKeys} entries (the oldest is evicted first). The clock is
 * injected. Keys are opaque strings chosen by the caller; nothing sensitive is stored.
 */
public final class AuthFailureLimiter {
    private static final class Entry { Instant windowStart; int failures; Instant lockedUntil; }

    private final Clock clock;
    private final int maxFailures;
    private final Duration window;
    private final Duration lockout;
    private final Map<String, Entry> table;

    public AuthFailureLimiter(Clock clock, int maxFailures, Duration window, Duration lockout, int maxKeys) {
        if (maxFailures < 1 || maxKeys < 1 || window.isNegative() || window.isZero() || lockout.isNegative() || lockout.isZero())
            throw new IllegalArgumentException("invalid auth rate limit settings");
        this.clock = clock;
        this.maxFailures = maxFailures;
        this.window = window;
        this.lockout = lockout;
        this.table = new LinkedHashMap<>(16, 0.75f, false) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, Entry> e) { return size() > maxKeys; }
        };
    }

    /** Seconds the key stays locked, or 0 when it may proceed. */
    public synchronized long retryAfterSeconds(String key) {
        Entry e = table.get(key);
        if (e == null || e.lockedUntil == null) return 0;
        Instant now = clock.instant();
        if (!now.isBefore(e.lockedUntil)) { table.remove(key); return 0; }
        return Math.max(1, Duration.between(now, e.lockedUntil).plusMillis(999).toSeconds());
    }

    public synchronized void recordFailure(String key) {
        Instant now = clock.instant();
        Entry e = table.get(key);
        if (e != null && e.lockedUntil != null && now.isBefore(e.lockedUntil)) return; // already locked: never extended
        if (e == null || e.lockedUntil != null || now.isAfter(e.windowStart.plus(window))) {
            table.remove(key); // re-insert so the entry counts as newest for eviction
            e = new Entry();
            e.windowStart = now;
            table.put(key, e);
        }
        if (++e.failures >= maxFailures) e.lockedUntil = now.plus(lockout);
    }

    public synchronized void recordSuccess(String key) {
        Entry e = table.get(key);
        if (e != null && (e.lockedUntil == null || !clock.instant().isBefore(e.lockedUntil))) table.remove(key);
    }

    synchronized int size() { return table.size(); }
}
