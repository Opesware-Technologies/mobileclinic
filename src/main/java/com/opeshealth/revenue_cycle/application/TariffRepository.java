package com.opeshealth.revenue_cycle.application;

import com.opeshealth.revenue_cycle.domain.Tariffs.*;
import java.util.List;
import java.util.Optional;

/** Port for the tariff price list and journal; runs inside the service's tenant-scoped transaction. */
public interface TariffRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    /** Atomically returns the current value and increments it; initialises at {@code start}. */
    long nextSequence(String tenantId, String name, int year, long start);

    /** Raises the counter so its next value is at least {@code nextValue}; never lowers it (legacy import). */
    void ensureSequenceAtLeast(String tenantId, String name, int year, long nextValue);
    boolean voucherNumberTaken(String tenantId, String voucherNumber);

    boolean tariffCodeExists(String tenantId, String tariffCode);
    void insertTariff(String tenantId, TariffPrice t);
    /** The tariff whose tariff code equals {@code ref}, else whose name equals it (case-insensitive); empty when the clinic configured none. */
    Optional<TariffPrice> findTariffByCodeOrName(String tenantId, String ref);
    Optional<TariffPrice> findTariff(String tenantId, String id, boolean forUpdate);
    /** Strictly by tariff code (case-insensitive), never by name; used by the bulk price import. */
    Optional<TariffPrice> findTariffByCode(String tenantId, String tariffCode, boolean forUpdate);
    /** Optimistic save: false when the stored version is not {@code before.version()}. */
    boolean saveTariff(String tenantId, TariffPrice before, TariffPrice after);
    Page<TariffPrice> tariffs(String tenantId, Category category, String cursor, int limit);

    // ---- maker-checker (D1080)
    void insertChange(String tenantId, TariffChange c);
    Optional<TariffChange> findChange(String tenantId, String id, boolean forUpdate);
    Page<TariffChange> changes(String tenantId, String status, String cursor, int limit);
    /** Records the decision on a draft; false when it is no longer a draft. */
    /** True when a draft with exactly this content is already waiting (an identical re-import proposes nothing new). */
    boolean draftExists(String tenantId, TariffChange c);
    boolean decideChange(String tenantId, String id, String status, String checker, java.time.Instant at, String note, String appliedRef);
    /** Creates a tariff from an approved change (approval id = the change id). */
    void insertApprovedTariff(String tenantId, TariffPrice t, String approvalId);
    /** Optimistic save from an approved change; stamps the approval id. */
    boolean saveApprovedTariff(String tenantId, TariffPrice before, TariffPrice after, String approvalId);
    boolean retireTariff(String tenantId, String id, java.time.Instant at, String approvalId);
    /** The approval that produced the tariff as it is now (null = entered before approval existed) and whether it is retired. */
    String approvalOf(String tenantId, String tariffId);

    void insertEntry(String tenantId, JournalEntry e);
    Optional<JournalEntry> findEntry(String tenantId, String id);
    Page<JournalEntry> entries(String tenantId, TransactionType type, String cursor, int limit);
}
