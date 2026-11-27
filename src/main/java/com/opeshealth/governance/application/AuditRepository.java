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

    /** Tenant chain, newest first, for the activity views. {@code actions} null/empty = all; {@code from} inclusive, {@code to} exclusive. */
    Page<Entry> activity(String tenantId, String actorId, String entityId, Set<String> actions, java.time.Instant from, java.time.Instant to, Set<String> facilityScope, Long beforeSeq, int limit);

    record Anchor(java.time.LocalDate day, long lastSeq, String lastHash, String hmac, String keyId, java.time.Instant createdAt) {}

    /** Daily chain-head anchor (append-only, one per tenant, chain and day; a second call the same day is a no-op). */
    void anchor(String tenantId, Chain chain, java.time.LocalDate day, Head head, String hmac, String keyId, java.time.Instant at);

    List<Anchor> anchors(String tenantId, Chain chain, int limit);

    /** Entries with {@code seq > afterSeq} in ascending order. */
    List<Entry> scan(String tenantId, Chain chain, long afterSeq, int limit);
}
