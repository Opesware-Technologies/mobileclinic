package com.opeshealth.research_ctms.application;

import com.opeshealth.research_ctms.domain.PharmacyExports.Source;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port for pharmacy category export jobs, their dispensation source and the study-protocol salt (V13000, V56000). */
public interface PharmacyExportRepository {
    record Salt(String protocolId, String salt, int keyVersion) {}

    record JobRow(String id, String category, String protocolId, int saltKeyVersion, String intendedUse, int kThreshold, List<String> requestedFacilityIds, List<String> includedFacilityIds, List<String> excludedFacilityIds,
                  String requestedBy, Instant requestedAt, String status, String errorCode, String errorMessage, long recordCount, long sourceRecordCount, long removedByK, String checksum, Long byteSize,
                  boolean zeroPhiAttested, String certificateId, String scrubbingLogId) {}

    /** Read-only: the salt row is created by the salt rotation flow (D460), never here. */
    Optional<Salt> studySalt(String tenantId, String protocolId);

    List<Source> dispensations(String tenantId, Set<String> facilityIds, int maxRows);

    long countDispensations(String tenantId, Set<String> facilityIds);

    void insertJob(String tenantId, JobRow job, String payload);

    Optional<JobRow> findJob(String tenantId, String id);

    List<JobRow> jobs(String tenantId, String afterId, int limit);
}
