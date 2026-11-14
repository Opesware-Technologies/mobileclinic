package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceRepository.Page;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.domain.AuditEntries.Entry;
import com.opeshealth.governance.domain.AuditEntries.Status;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction. Append-only: there is no update or delete. */
public interface AuditRepository {
    record Head(long lastSeq, String lastHash) {}

    /** Creates the chain head if missing and returns it locked FOR UPDATE (serialises appends). */
    Head lockHead(String tenantId, Chain chain);

    void append(String tenantId, Entry e, Head newHead);

    Optional<Head> head(String tenantId, Chain chain);

    Optional<Entry> find(String tenantId, String id, Chain chain);

    /** By id in either chain (legacy import idempotency: a uuid is unique per tenant across both chains). {@code id} must be a valid UUID. */
    Optional<Entry> findAnyChain(String tenantId, String id);

    /** The entry imported from this legacy id into this chain, if any (D212). */
    Optional<Entry> findLegacy(String tenantId, Chain chain, String legacyId);

    /** {@code facilityScope == null} means every facility; otherwise organisation-wide rows plus those facilities. */
    Page<Entry> page(String tenantId, Chain chain, String action, Status status, String actorId, String entityId, Set<String> facilityScope, String cursor, int limit);

    /** Entries with {@code seq > afterSeq} in ascending order. */
    List<Entry> scan(String tenantId, Chain chain, long afterSeq, int limit);
}
