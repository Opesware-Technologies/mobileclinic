package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.domain.Ordering.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port of the G1 module 8, 9 and 10 records. RLS comes from the surrounding tenant transaction; the tenant is also passed explicitly. {@code update} is optimistic: false when the version moved. */
public interface OrderingRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    void insertOrderSet(String t, OrderSet o);
    Optional<OrderSet> findOrderSet(String t, String id, boolean forUpdate);
    boolean updateOrderSet(String t, OrderSet o, long expectedVersion);
    void insertOrderSetRevision(String t, OrderSet before, String actor, Instant at);
    Page<OrderSet> pageOrderSets(String t, Set<String> scope, String status, String cursor, int limit);

    void insertVerbal(String t, VerbalOrder o);
    Optional<VerbalOrder> findVerbal(String t, String id, boolean forUpdate);
    boolean updateVerbal(String t, VerbalOrder o, long expectedVersion);
    Page<VerbalOrder> pageVerbal(String t, Set<String> scope, String patientId, String state, String cursor, int limit);

    void insertRecon(String t, Reconciliation r);
    Optional<Reconciliation> findRecon(String t, String id, boolean forUpdate);
    boolean updateRecon(String t, Reconciliation r, long expectedVersion);
    Page<Reconciliation> pageRecon(String t, Set<String> scope, String patientId, String state, String cursor, int limit);

    void insertRefill(String t, RefillRequest r);
    Optional<RefillRequest> findRefill(String t, String id, boolean forUpdate);
    boolean updateRefill(String t, RefillRequest r, long expectedVersion);
    Page<RefillRequest> pageRefill(String t, Set<String> scope, String patientId, String state, String cursor, int limit);

    void insertRule(String t, CdsRule r);
    Optional<CdsRule> findRule(String t, String id, boolean forUpdate);
    boolean updateRule(String t, CdsRule r, long expectedVersion);
    void insertRuleRevision(String t, CdsRule before, String actor, Instant at);
    Page<CdsRule> pageRules(String t, Set<String> scope, String kind, String status, String cursor, int limit);
    List<CdsRule> activeRules(String t, String facilityId, String kind);

    Optional<Setting> findSetting(String t, String key, boolean forUpdate);
    List<Setting> settings(String t);
    void insertSetting(String t, Setting s);
    boolean updateSetting(String t, Setting s, long expectedVersion);
    void insertSettingRevision(String t, Setting s);
}
