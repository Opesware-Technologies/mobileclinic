package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.domain.Shortfall;
import com.opeshealth.orders_medication.domain.StockLot;
import com.opeshealth.orders_medication.domain.StockMovement;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). */
public interface StockRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    record Summary(int lots, long totalUnits, int lowStockLots) {}

    Optional<StockLot> findLot(String tenantId, String id, boolean forUpdate);
    Optional<StockLot> findLotByNameAndBatch(String tenantId, String facilityId, String name, String batch, boolean forUpdate);
    void insertLot(String tenantId, StockLot lot);
    /** Appends a ledger entry and moves the projection in the same statement sequence; returns the new balance. */
    int applyMovement(String tenantId, StockLot lot, StockMovement.Kind kind, int quantity, String reference, String reason, boolean expiredLot, String actor, Instant at);

    /** True when a movement of this kind for this lot and reference already exists (the replay guard of returns). */
    boolean movementExists(String tenantId, String lotId, String reference, StockMovement.Kind kind);

    /** True when a dispense movement for this lot and reference already exists (the replay guard of {@code StockService.dispense}). */
    boolean dispensed(String tenantId, String lotId, String reference);

    Page<StockLot> search(String tenantId, String text, StockLot.Category category, boolean fefo, boolean lowOnly, Set<String> facilityScope, String cursor, int limit);
    Summary summary(String tenantId, Set<String> facilityScope);
    Page<StockMovement> movements(String tenantId, String lotId, String cursor, int limit);

    void insertShortfall(String tenantId, Shortfall s);
    Page<Shortfall> shortfalls(String tenantId, Shortfall.Status status, Set<String> facilityScope, String cursor, int limit);
    Optional<Shortfall> findShortfall(String tenantId, String id);
    void resolveShortfall(String tenantId, String id, String resolution, String actor, Instant at);

    /** @return false when the event was already processed by this consumer. */
    boolean markProcessed(String tenantId, String consumer, String eventId);
    Optional<Offset> offset(String tenantId, String consumer);
    void saveOffset(String tenantId, String consumer, Instant at, String eventId);

    record Offset(Instant at, String eventId) {}
}
