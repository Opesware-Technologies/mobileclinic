package com.opeshealth.public_health.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Port for the published-standard registers (one typed table + a versioned per-tenant config table). */
public interface StdRepository {
    record Rec(String id, String module, String kind, String facilityId, String subjectRef, String parentId, String code, LocalDate eventDate, int isoYear, int isoWeek,
               String classification, String status, Map<String, Object> data, String createdBy, Instant createdAt, Instant updatedAt, long version) {}

    record Page<T>(List<T> items, String nextCursor) {}

    record Filter(String code, String classification, String status, String parentId, String subjectRef, LocalDate from, LocalDate to, Integer isoYear, Integer isoWeek) {
        public static Filter none() { return new Filter(null, null, null, null, null, null, null, null, null); }
    }

    record Cfg(Map<String, Object> value, long version) {}

    record Balance(String vaccine, String lotNumber, String expiryDate, long balance, long wastage) {}

    void insert(String tenant, Rec r);

    Optional<Rec> find(String tenant, String module, String kind, String id, boolean lock);

    boolean save(String tenant, Rec before, Rec after);

    Page<Rec> list(String tenant, String module, String kind, Filter f, Set<String> facilityScope, String cursor, int limit);

    /** Unpaged, capped read for report computation (never more than {@code max} rows; oldest first). */
    List<Rec> scan(String tenant, String module, String kind, Filter f, Set<String> facilityScope, int max);

    long count(String tenant, String module, String kind, String code, LocalDate from, LocalDate to, Set<String> facilityScope);

    List<Balance> stockBalance(String tenant, Set<String> facilityScope);

    Optional<Cfg> config(String tenant, String module, String key);

    /** expectedVersion 0 = create (must not exist); otherwise optimistic update. False when the precondition does not hold. */
    boolean putConfig(String tenant, String module, String key, Map<String, Object> value, long expectedVersion, String actor, Instant at);
}
