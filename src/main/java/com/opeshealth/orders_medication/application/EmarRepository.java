package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.domain.Emar.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface EmarRepository {
    Optional<Config> config(String t);

    /** Insert when expectedVersion is 0, else update only when the stored version matches; returns false on a version mismatch. */
    boolean saveConfig(String t, long expectedVersion, int window, int timeCritical, String by, Instant at);

    List<HighAlert> highAlerts(String t);

    boolean addHighAlert(String t, HighAlert h);

    boolean removeHighAlert(String t, String key);

    boolean isHighAlert(String t, String drugCode, String drugClass);

    void insertOrder(String t, Order o);

    Optional<Order> order(String t, String id);

    default List<Order> orders(String t, String patientId, java.util.Set<String> facilities, int limit) { return orders(t, patientId, null, facilities, limit); }

    /** prn null = every order; true = PRN orders only; false = scheduled-only orders. */
    List<Order> orders(String t, String patientId, Boolean prn, java.util.Set<String> facilities, int limit);

    /** Latest administered_at of a 'given' dose per order id (orders never given are absent). */
    java.util.Map<String, Instant> lastGiven(String t, java.util.Collection<String> orderIds);

    /** Serialises PRN doses of one order (transaction-scoped lock) so the minimum interval cannot be raced. */
    void lockOrder(String t, String orderId);

    void insertAdministration(String t, Administration a);

    Optional<Administration> administration(String t, String id);

    /** Read the current decision with the task and, when supplied, its tenant-scoped retry key locked until commit. */
    Optional<Administration> administrationForDecision(String tenant, String taskId, String receiptKey);

    /** Every administration of one order (filtered by order id in SQL, so no patient-wide limit can hide it). */
    List<Administration> administrationsForOrder(String t, String orderId, int limit);
    List<Administration> administrations(String t, String patientId, String status, Instant dueBefore, java.util.Set<String> facilities, int limit);

    /** Only a still-scheduled task may be decided; returns false when it was already decided (race). */
    boolean decide(String t, Administration a);

    // ---- C-01 product barcodes ----
    Optional<ProductBarcode> productBarcode(String t, String barcode);
    List<ProductBarcode> productBarcodes(String t, String drugCode, int limit);
    boolean addProductBarcode(String t, ProductBarcode b);
    /** Removes by the mapping's surrogate id (not the barcode, which another tenant could also hold). */
    boolean removeProductBarcode(String t, String id);

    /** Bedside evidence stored with a decided 'given' administration (C-01/C-02/C-04/C-07). */
    record Evidence(String patientIdMethod, String patientIdReason, boolean identityConfirmed, String productIdMethod, String productIdReason, String productBarcode, String productLot,
                    String allergyOverrideReason, String secondCheckMethod, Instant witnessedAt) {}
    void saveEvidence(String t, String taskId, Evidence e);
    Optional<Evidence> evidence(String t, String taskId);

    // ---- C-07 witness PIN and one-time witness tokens ----
    record WitnessPin(String subjectId, String pinHash, int failedAttempts, Instant lockedUntil) {}
    Optional<WitnessPin> witnessPin(String t, String subjectId);
    void upsertWitnessPin(String t, String subjectId, String pinHash, Instant at);
    boolean deleteWitnessPin(String t, String subjectId);
    void recordPinFailure(String t, String subjectId, int failedAttempts, Instant lockedUntil, Instant at);
    void insertWitnessToken(String t, String tokenHash, String taskId, String witnessId, String giverId, Instant createdAt, Instant expiresAt);
    /** Marks an unused, unexpired token for this task and giver as used; returns the witness id. */
    Optional<String> consumeWitnessToken(String t, String tokenHash, String taskId, String giverId, Instant now);
    /** PRN: a one-time witness token bound to the ORDER (the dose's task does not exist until it is given). */
    void insertPrnWitnessToken(String t, String tokenHash, String orderId, String witnessId, String giverId, Instant createdAt, Instant expiresAt);
    Optional<String> consumePrnWitnessToken(String t, String tokenHash, String orderId, String giverId, Instant now);
    /** C-05: receipt facts of a write (event time vs received time, device clock skew). Set while the task is still scheduled, in the same transaction as decide. */
    record Receipt(Instant receivedAt, boolean recordedOffline, Long deviceClockSkewSeconds, boolean clockSkewFlagged) {}
    default boolean recordReceipt(String t, String id, Receipt r) { return true; }
    default Optional<Receipt> receipt(String t, String id) { return Optional.empty(); }

    /** C-06: a refused offline write the nurse resolved on the device; supervisors are notified from this table. */
    record OfflineReview(String id, String taskId, String facilityId, String patientId, String writeKind, String idempotencyKey, Integer errorStatus, String errorDetail,
                         String resolution, String note, Instant eventAt, String reportedBy, Instant reportedAt) {}
    /** @return false when this user already reported the same queued write (same Idempotency-Key). */
    default boolean insertOfflineReview(String t, OfflineReview r) { throw new UnsupportedOperationException(); }
    default Optional<OfflineReview> offlineReview(String t, String reportedBy, String idempotencyKey) { return Optional.empty(); }
}
