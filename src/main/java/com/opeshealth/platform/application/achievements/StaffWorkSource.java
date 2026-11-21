package com.opeshealth.platform.application.achievements;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;

/**
 * Read-only port through which a domain module reports how much work ONE staff member recorded in its own tables ("My achievements"). Each module
 * implements it over its own schema only (no cross-module table reads); the workforce module collects every implementation as a list of beans.
 *
 * <p>Rules for implementations: count only rows whose actor column is exactly {@code actorId} (the verified caller; never a parameter a client chose);
 * counts and ids only, never names, notes or clinical values; called inside the caller's tenant transaction (forced RLS) and filtered by tenant
 * explicitly too. Patient ids leave the module only to be de-duplicated in memory into ONE aggregate number; they are never returned to a client.
 */
public interface StaffWorkSource {
    /**
     * How a metric adds up: ACTION = one row is one recorded task (summed into the total); DETAIL = a finer view of rows already counted by an ACTION
     * metric (e.g. temperatures within vitals sets; never summed); PATIENTS = a distinct-patient count (never summed).
     */
    enum Kind { ACTION, DETAIL, PATIENTS }

    /** One metric this source can count: a stable key (e.g. "vitals.temperature"), the staff roles it is shown to, its data source (table.column) and kind. */
    record Metric(String key, Set<String> roles, String source, Kind kind) {
        public Metric { roles = Set.copyOf(roles); }
    }

    /** The metrics this source can count. */
    Set<Metric> metrics();

    /** Counts of the requested metric keys (only keys of {@link #metrics()}) recorded by {@code actorId} in [from, to). Missing keys mean 0. */
    Map<String, Long> count(String tenantId, String actorId, Instant from, Instant to, Set<String> keys);

    /** Ids of the distinct patients the actor recorded work for in [from, to), over the requested metric keys. Used only for one aggregate count. */
    Set<String> patients(String tenantId, String actorId, Instant from, Instant to, Set<String> keys);

    /** The local days (in {@code zone}) in [from, to) on which the actor recorded at least one of the requested metrics. */
    Set<LocalDate> activeDays(String tenantId, String actorId, Instant from, Instant to, ZoneId zone, Set<String> keys);
}
