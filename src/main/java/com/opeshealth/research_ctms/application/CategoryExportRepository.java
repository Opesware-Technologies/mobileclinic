package com.opeshealth.research_ctms.application;

import com.opeshealth.research_ctms.domain.CategoryExports.PrivacyConfig;
import com.opeshealth.research_ctms.domain.CategoryExports.Status;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Persistence of the category export job engine. Every call runs inside a tenant-scoped transaction (RLS, forced). */
public interface CategoryExportRepository {
    record JobRow(String id, String category, String domain, String format, String irbProtocol, String intendedUse, List<String> facilityIds, int kThreshold, int smallCellThreshold, int maxRows, long maxBytes,
                  String requestedBy, List<String> requesterRoles, Instant requestedAt, Status status, Instant startedAt, Instant finishedAt, Instant expiresAt, String cancelledBy, String errorCode, String errorMessage,
                  Integer saltKeyVersion, Long recordCount, Long sourceRecordCount, Long removedByKAnonymity, String filename, String mimeType, String checksumSha256, Long byteSize, String privacyReport, long version) {}

    record Result(int saltKeyVersion, long recordCount, long sourceRecordCount, long removedByKAnonymity, String filename, String mimeType, String checksumSha256, long byteSize, String privacyReport, String payload, Instant expiresAt) {}

    Optional<PrivacyConfig> privacyConfig(String tenantId);

    /** Insert when {@code expectedVersion} is null and no row exists; otherwise update only when the stored version matches. */
    boolean savePrivacyConfig(String tenantId, PrivacyConfig cfg, Long expectedVersion, String actor, Instant at);

    void insert(String tenantId, JobRow job);

    Optional<JobRow> find(String tenantId, String id);

    List<JobRow> list(String tenantId, Instant beforeAt, String beforeId, int limit);

    /** Claims up to {@code limit} queued jobs (FOR UPDATE SKIP LOCKED) and marks them running; returns the claimed rows. */
    List<JobRow> claimQueued(String tenantId, int limit, Instant at);

    boolean succeed(String tenantId, String id, long expectedVersion, Result r, Instant at);

    boolean fail(String tenantId, String id, long expectedVersion, String code, String message, Instant at);

    boolean cancel(String tenantId, String id, long expectedVersion, String actor, Instant at);

    /** succeeded -> expired (payload dropped) for every job whose expiry has passed; returns the count. */
    int expireDue(String tenantId, Instant now, int limit);

    Optional<String> payload(String tenantId, String id);
}
