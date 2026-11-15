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

    void insertEntry(String tenantId, JournalEntry e);
    Optional<JournalEntry> findEntry(String tenantId, String id);
    Page<JournalEntry> entries(String tenantId, TransactionType type, String cursor, int limit);
}
