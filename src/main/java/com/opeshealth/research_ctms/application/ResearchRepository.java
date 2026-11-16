package com.opeshealth.research_ctms.application;

import com.opeshealth.research_ctms.domain.DeidPipelines.Origin;
import com.opeshealth.research_ctms.domain.DeidPipelines.Pipeline;
import com.opeshealth.research_ctms.domain.ExportJobs.Artefact;
import com.opeshealth.research_ctms.domain.ExportJobs.Job;
import com.opeshealth.research_ctms.domain.Licensing.Agreement;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Category;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Entry;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Operation;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). Saves are optimistic (version) and bump it; false = mismatch. */
public interface ResearchRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    /** One balance movement or in-kind order of an agreement; the table is insert-only. */
    record LedgerEntry(String id, String facilityId, String agreementId, String kind, long amountXaf, long records, long balanceAfterXaf, String reference, String payoutMethod, String accountHint, String productId,
                       String productName, String partnerName, Integer quantity, String deliveryStatus, Instant estimatedArrival, String actor, Instant createdAt) {}

    /** Atomically returns the current value and increments it; initialises at {@code start}. */
    long nextSequence(String tenantId, String name, String scope, long start);

    void insertAgreement(String tenantId, Agreement a);
    Optional<Agreement> findAgreement(String tenantId, String facilityId, boolean forUpdate);
    boolean saveAgreement(String tenantId, Agreement before, Agreement after);
    Page<Agreement> agreements(String tenantId, Set<String> facilityScope, String cursor, int limit);
    void insertLedger(String tenantId, LedgerEntry e);
    Optional<LedgerEntry> findLedger(String tenantId, String facilityId, String id);
    Page<LedgerEntry> ledger(String tenantId, String facilityId, String cursor, int limit);

    /** Module 81 ingest (V38210) and salt rotation (V38211). */
    Set<String> knownIngestKeys(String tenantId, Set<String> candidateKeys);
    boolean insertIngestKey(String tenantId, String externalKey, String facilityId, String dispensationId);
    void insertDispensation(String tenantId, String id, com.opeshealth.research_ctms.domain.PharmacyIngest.Record r, java.time.Instant dispensedAt, String actor);
    void insertIngestDeadLetter(String tenantId, String id, String facilityId, String errorsJson, String payloadDigest);
    Optional<com.opeshealth.research_ctms.domain.StudySalts.Salt> findSalt(String tenantId, String protocolId, boolean forUpdate);
    void upsertSalt(String tenantId, com.opeshealth.research_ctms.domain.StudySalts.Salt s, String actor);
    void insertSaltRotation(String tenantId, String protocolId, int keyVersion, String actor);
    List<Entry> allScrubbing(String tenantId, int max);

    void insertScrubbing(String tenantId, Entry e);
    Page<Entry> scrubbing(String tenantId, Category category, Operation operation, String cursor, int limit);

    void insertPipeline(String tenantId, Pipeline p);
    Optional<Pipeline> findPipeline(String tenantId, String id, boolean forUpdate);
    boolean savePipeline(String tenantId, Pipeline before, Pipeline after);
    boolean liveNameTaken(String tenantId, String name, String exceptId);
    Page<Pipeline> pipelines(String tenantId, Origin origin, boolean includeRetired, String cursor, int limit);

    /** Consent status of each facility's licensing agreement ('active' only after signature); a facility without an agreement is absent from the map. */
    Map<String, String> consentByFacility(String tenantId, Set<String> facilityIds);

    void insertExportJob(String tenantId, Job j);
    Optional<Job> findExportJob(String tenantId, String id, boolean forUpdate);
    /** A state transition (queued to running, running to completed or failed); false = the stored version no longer matches. */
    boolean saveExportJob(String tenantId, Job before, Job after);
    Page<Job> exportJobs(String tenantId, ExportJobsStatusFilter status, String cursor, int limit);
    void insertArtefact(String tenantId, Artefact a, String payload);
    Optional<Artefact> findArtefact(String tenantId, String jobId);

    // ---- legacy import (Pass 6J, D214-D216): additive, insert-only -------------------------------------------------------------
    /** Typed agreement with this id anywhere in the tenant (ids are unique per tenant). */
    Optional<Agreement> findAgreementById(String tenantId, String id);
    /** Inserts a legacy agreement with its balances and signature exactly as given (fills a V13000 row with no typed id, never a typed one); false = a typed row exists. */
    boolean importAgreement(String tenantId, Agreement a);
    /** True when a ledger entry with this id or reference already exists. */
    boolean ledgerIdOrReferenceTaken(String tenantId, String id, String reference);
    /** All ledger entries of an agreement (read-back for reconciliation). */
    List<LedgerEntry> ledgerOfAgreement(String tenantId, String agreementId);
    Optional<Entry> findScrubbing(String tenantId, String logId);

    enum ExportJobsStatusFilter { ANY, QUEUED, RUNNING, COMPLETED, FAILED }
}
