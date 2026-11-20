package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.domain.Rx;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port of the prescription order tables; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant, the tenant is also in every predicate). */
public interface RxRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    /** Inserts the order and its lines. */
    void insert(String tenantId, Rx.Order order);

    Optional<Rx.Order> find(String tenantId, String id, boolean forUpdate);

    /** Moves the state fields (state, prescriber, verification, reasons, updated_at) when the stored version equals {@code expectedVersion}; bumps the version. False = stale. */
    boolean update(String tenantId, Rx.Order next, long expectedVersion);

    /** Replaces the lines of an order that is still amendable; quantities dispensed or returned are not touched (they are zero for an amendable order). */
    void replaceLines(String tenantId, String orderId, List<Rx.Line> lines);

    void insertRevision(String tenantId, String orderId, String snapshotJson, String actor, Instant at);

    /** Adds to the projection of one line (the same transaction as the dispensing record). */
    void addToLine(String tenantId, String orderId, int lineNo, int dispensedDelta, int returnedDelta);

    void insertDispensing(String tenantId, Rx.Dispensing d);

    Optional<Rx.Dispensing> findDispensing(String tenantId, String id);

    Page<Rx.Dispensing> dispensings(String tenantId, String orderId, String cursor, int limit);

    Page<Rx.Order> page(String tenantId, Set<String> facilityScope, String patientId, String encounterId, Rx.State state, String cursor, int limit);

    /** Orders of a consultation that may still be dispensed and contain this medication with something left to supply (oldest first), for the pharmacy worklist hand-off. */
    List<Rx.Order> dispensableFor(String tenantId, String encounterId, String medicationId);

    // ---- C-14 (W5) ------------------------------------------------------------------------------------------------------------
    /** A dispensing with its scan outcome, or a void pointing at the dispensing it reverses. */
    default void insertDispensing(String tenantId, Rx.Dispensing d, String scanBarcode, String scanSkippedReason, String voidsDispensingId) { insertDispensing(tenantId, d); }

    /** The void of a dispensing, if any. */
    default Optional<Rx.Dispensing> findVoidOf(String tenantId, String dispensingId) { return Optional.empty(); }

    record OverrideRecord(String id, String orderId, long orderVersion, String facilityId, String alertKey, String alertType, String severity, String message, String datasetId, String reason,
                          String actor, Instant occurredAt) {}

    default void insertOverride(String tenantId, OverrideRecord o) { throw new UnsupportedOperationException("overrides are not stored by this repository"); }

    default List<OverrideRecord> overrides(String tenantId, String orderId) { return List.of(); }
}
