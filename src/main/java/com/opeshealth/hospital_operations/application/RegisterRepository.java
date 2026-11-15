package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.domain.Registers.CatalogueItem;
import com.opeshealth.hospital_operations.domain.Registers.RegisterRecord;
import com.opeshealth.hospital_operations.domain.Registers.StatusEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Port of the operational registers (D600). Every method runs inside a tenant-scoped transaction (RLS bound). */
public interface RegisterRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    record SummaryRow(String kind, String status, String unit, long count, BigDecimal totalQuantity, long flaggedCount) {}

    void insertItem(String tenantId, CatalogueItem item);
    Optional<CatalogueItem> findItem(String tenantId, String module, String id, boolean forUpdate);
    Optional<CatalogueItem> findItemByCode(String tenantId, String module, String code, boolean forUpdate);
    /** Optimistic update: false when the stored version is not {@code before.version()}. */
    boolean saveItem(String tenantId, CatalogueItem before, CatalogueItem after);
    Page<CatalogueItem> items(String tenantId, String module, Boolean active, String cursor, int limit);
    boolean recordsExistOfKind(String tenantId, String module, String kind);

    void insertRecord(String tenantId, RegisterRecord record);
    Optional<RegisterRecord> findRecord(String tenantId, String module, String id, boolean forUpdate);
    boolean saveRecord(String tenantId, RegisterRecord before, RegisterRecord after);
    Page<RegisterRecord> records(String tenantId, String module, String kind, String status, Boolean flagged, Instant from, Instant to, String subjectRef, Set<String> facilityScope, String cursor, int limit);

    void insertEvent(String tenantId, String module, StatusEvent event);
    List<StatusEvent> history(String tenantId, String recordId);
    Map<String, List<StatusEvent>> historyOf(String tenantId, List<String> recordIds);

    List<SummaryRow> summary(String tenantId, String module, Instant from, Instant to, Set<String> facilityScope);
}
