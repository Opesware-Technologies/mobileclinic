package com.opeshealth.analytics_ai.application;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Read port for the clinical and operational reports: one aggregate query per report, scoped to the tenant and the facility set given. */
public interface ClinicalReportsReadModel {
    /** Runs report {@code reportId} for [from, to] (inclusive days) over {@code facilities} (may hold TenantContext.ALL_FACILITIES); returns at most {@code limit} rows keyed by column key. */
    List<Map<String, Object>> run(String reportId, String tenantId, Set<String> facilities, LocalDate from, LocalDate to, LocalDate today, int limit);

    /** The clinic's configured minimum cell size (null when never set). */
    Integer configuredMinCellSize(String tenantId);
}
