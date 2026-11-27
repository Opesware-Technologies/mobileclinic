package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.domain.Shortfall;
import com.opeshealth.orders_medication.domain.StockCount;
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

    /** Pharmacy audit: records the receipt details (supplier, delivery note, unit cost, selling price) given at a receipt; a null field keeps the stored value. */
    default void updateReceipt(String tenantId, String lotId, StockLot.Receipt receipt) {}
    /** Appends a ledger entry and moves the projection in the same statement sequence; returns the new balance. */
    default int applyMovement(String tenantId, StockLot lot, StockMovement.Kind kind, int quantity, String reference, String reason, boolean expiredLot, String actor, Instant at) {
        return applyMovement(tenantId, lot, kind, quantity, reference, reason, expiredLot, actor, at, null);
    }

    /** As above, carrying the pharmacist's FEFO authorisation when a non-first-expiring lot was chosen. Refuses (StockLot.StockValidationException) a movement that would take the balance below zero. */
    int applyMovement(String tenantId, StockLot lot, StockMovement.Kind kind, int quantity, String reference, String reason, boolean expiredLot, String actor, Instant at, FefoAuthorisation fefo);

    /** The pharmacist authorisation recorded on a dispense that is not the first-expiring valid lot of the item. */
    record FefoAuthorisation(String recommendedLotId, String reason, String authorisedBy) {}

    /** Every lot of one item (same facility, case-insensitive name), earliest expiry first, lots without an expiry date last. */
    List<StockLot> itemLots(String tenantId, String facilityId, String name, boolean forUpdate);

    /** Optimistic status change; false when the lot's version is no longer {@code expectedVersion}. Bumps the version. {@code expiry} replaces the expiry date only when non-null. */
    boolean updateStatus(String tenantId, String lotId, long expectedVersion, StockLot.Status status, java.time.LocalDate expiry);
    void insertStatusEvent(String tenantId, String facilityId, String lotId, StockLot.Status from, StockLot.Status to, String reason, java.time.LocalDate expiry, String actor, Instant at);

    /** True when a movement of this kind for this lot and reference already exists (the replay guard of returns). */
    boolean movementExists(String tenantId, String lotId, String reference, StockMovement.Kind kind);

    /** True when a dispense movement for this lot and reference already exists (the replay guard of {@code StockService.dispense}). */
    boolean dispensed(String tenantId, String lotId, String reference);

    /** C-14: the dispense movements recorded under one reference (FEFO may spill over several lots): lot id -> units deducted (positive). */
    default java.util.Map<String, Integer> deductions(String tenantId, String reference) { return java.util.Map.of(); }

    Page<StockLot> search(String tenantId, String text, StockLot.Category category, boolean fefo, boolean lowOnly, Set<String> facilityScope, String cursor, int limit);
    Summary summary(String tenantId, Set<String> facilityScope);
    Page<StockMovement> movements(String tenantId, String lotId, String cursor, int limit);

    void insertShortfall(String tenantId, Shortfall s);
    Page<Shortfall> shortfalls(String tenantId, Shortfall.Status status, Set<String> facilityScope, String cursor, int limit);
    Optional<Shortfall> findShortfall(String tenantId, String id);
    /** Closes an open shortfall with a typed resolution; false when it was no longer open (a concurrent resolution won). */
    boolean resolveShortfallTyped(String tenantId, String id, Shortfall.ResolutionType type, String note, String ref, Integer quantity, String lotId, String sourceLotId, String actor, Instant at);

    /** Inserts the item threshold only when none exists; true when written. */
    boolean insertThresholdIfAbsent(String tenantId, String facilityId, String itemName, int value, String actor);
    /** Sets (or replaces) the item threshold for a site. */
    void upsertThreshold(String tenantId, String facilityId, String itemName, int value, String actor);

    void insertCount(String tenantId, StockCount count);
    Optional<StockCount> findCount(String tenantId, String id, boolean forUpdate);
    void insertSignature(String tenantId, String countId, StockCount.SignerRole role, String signer, Instant at);
    void markCountStatus(String tenantId, String countId, StockCount.Status status, Instant appliedAt);
    Page<StockCount> counts(String tenantId, Set<String> facilityScope, String cursor, int limit);

    /** @return false when the event was already processed by this consumer. */
    boolean markProcessed(String tenantId, String consumer, String eventId);
    Optional<Offset> offset(String tenantId, String consumer);
    void saveOffset(String tenantId, String consumer, Instant at, String eventId);

    record Offset(Instant at, String eventId) {}
}
