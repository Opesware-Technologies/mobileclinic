package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/** Shared guards of the G1 module 8, 9 and 10 services: role before body, facility on every call and replay, Idempotency-Key, If-Match, audit, outbox event. */
abstract class OrderingSupport {
    protected final TenantScopedTransactions tx;
    protected final OrderingRepository repo;
    protected final StockEvents events;
    protected final IdempotencyKeys idempotency;
    protected final Clock clock;
    protected AuditRecorder audit = AuditRecorder.NONE;

    protected OrderingSupport(TenantScopedTransactions tx, OrderingRepository repo, StockEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    protected Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    /** Idempotent create: the same key and request returns the first result (facility re-checked); the same key with another request is a 409. */
    protected <T> T idempotentCreate(TenantContext ctx, String key, String seed, Function<String, Optional<T>> byId, Function<T, String> idOf, Function<T, String> facilityOf, Supplier<T> create) {
        requireKey(key);
        String hash = IdempotencyKeys.sha256(seed);
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isPresent()) {
            if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
            T replayed = byId.apply(prior.get().resultId()).orElseThrow();
            requireFacility(ctx, facilityOf.apply(replayed));
            return replayed;
        }
        T made = create.get();
        idempotency.remember(ctx.tenantId(), key, hash, idOf.apply(made));
        return made;
    }

    protected void record(TenantContext ctx, String facilityId, String action, String entityId, String details, String aggregateType, String eventType) {
        audit.record(ctx, facilityId, action, entityId, details);
        events.publish(ctx, facilityId, entityId, aggregateType, eventType, "{\"id\":\"" + entityId + "\"}");
    }

    protected static void checkVersion(long actual, long ifMatch, String what) {
        if (actual != ifMatch) throw new StockException(Kind.PRECONDITION_FAILED, "the " + what + " was changed by someone else (version " + actual + ")");
    }

    protected static void saved(boolean ok, String what) { if (!ok) throw new StockException(Kind.PRECONDITION_FAILED, "the " + what + " was changed by someone else"); }

    static String requireText(String v, String what, int max) {
        if (v == null || v.isBlank()) throw new StockException(Kind.INVALID, what + " is required");
        if (v.trim().length() > max) throw new StockException(Kind.INVALID, what + " is too long");
        return v.trim();
    }

    static String optionalText(String v, String what, int max) {
        if (v == null || v.isBlank()) return "";
        if (v.trim().length() > max) throw new StockException(Kind.INVALID, what + " is too long");
        return v.trim();
    }

    static String oneOf(String v, Set<String> allowed, String what) {
        if (v == null || !allowed.contains(v)) throw new StockException(Kind.INVALID, what + " must be one of " + new java.util.TreeSet<>(allowed));
        return v;
    }

    static void requireKey(String key) {
        if (key == null || key.isBlank()) throw new StockException(Kind.INVALID, "Idempotency-Key header is required");
    }

    static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new StockException(Kind.FORBIDDEN, "role not permitted");
    }
}
