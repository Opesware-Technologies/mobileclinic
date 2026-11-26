package com.opeshealth.platform.application.nativeauth;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Bounded in-memory map of short-lived, single-use entries (flows, codes, pending enrolments). Per instance by design (see NATIVE_AUTH notes). */
final class Expiring<T> {
    private record Entry<T>(T value, Instant expires) {}

    private final Map<String, Entry<T>> map = new ConcurrentHashMap<>();
    private final Clock clock;
    private final int max;

    Expiring(Clock clock, int max) { this.clock = clock; this.max = max; }

    void put(String id, T value, Instant expires) {
        if (map.size() >= max) purge();
        if (map.size() >= max) throw NativeAuthException.rateLimited(30);
        map.put(id, new Entry<>(value, expires));
    }

    T get(String id) {
        if (id == null) return null;
        Entry<T> e = map.get(id);
        if (e == null) return null;
        if (!clock.instant().isBefore(e.expires())) { map.remove(id, e); return null; }
        return e.value();
    }

    /** Removes and returns the live entry (single use); null when absent or expired. */
    T take(String id) {
        if (id == null) return null;
        Entry<T> e = map.remove(id);
        return e == null || !clock.instant().isBefore(e.expires()) ? null : e.value();
    }

    void remove(String id) { if (id != null) map.remove(id); }

    private void purge() {
        Instant now = clock.instant();
        map.entrySet().removeIf(e -> !now.isBefore(e.getValue().expires()));
    }
}
