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
}
