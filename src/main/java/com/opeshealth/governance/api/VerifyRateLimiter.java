package com.opeshealth.governance.api;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Fixed-window per-key request limiter for the public verification route (in memory, bounded number of keys, oldest evicted first). */
final class VerifyRateLimiter {
    private record Window(Instant start, int count) {}

    private final Clock clock;
    private final int max;
    private final Duration window;
    private final Map<String, Window> windows;

    VerifyRateLimiter(Clock clock, int max, Duration window, int maxKeys) {
        this.clock = clock; this.max = Math.max(1, max); this.window = window;
        this.windows = new LinkedHashMap<>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, Window> e) { return size() > maxKeys; }
        };
    }

    /** Counts one request; returns 0 when allowed, otherwise the seconds until the window resets (the request is refused and not counted). */
    synchronized long acquire(String key) {
        Instant now = clock.instant();
        Window w = windows.get(key);
        if (w == null || !now.isBefore(w.start().plus(window))) w = new Window(now, 0);
        if (w.count() >= max) {
            windows.put(key, w);
            return Math.max(1, Duration.between(now, w.start().plus(window)).toSeconds());
        }
        windows.put(key, new Window(w.start(), w.count() + 1));
        return 0;
    }
}
