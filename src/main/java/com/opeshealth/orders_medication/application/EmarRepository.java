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

    List<Order> orders(String t, String patientId, java.util.Set<String> facilities, int limit);

    void insertAdministration(String t, Administration a);

    Optional<Administration> administration(String t, String id);

    /** Every administration of one order (filtered by order id in SQL, so no patient-wide limit can hide it). */
    List<Administration> administrationsForOrder(String t, String orderId, int limit);
    List<Administration> administrations(String t, String patientId, String status, Instant dueBefore, java.util.Set<String> facilities, int limit);

    /** Only a still-scheduled task may be decided; returns false when it was already decided (race). */
    boolean decide(String t, Administration a);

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
