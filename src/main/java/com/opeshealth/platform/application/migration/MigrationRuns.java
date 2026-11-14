package com.opeshealth.platform.application.migration;

/** Port over {@code platform.migration_run} (append-only audit of every import run, dry runs included); runs inside the caller's tenant-scoped transaction. */
public interface MigrationRuns {
    void save(String tenantId, String runId, String module, String facilityId, String actor, boolean dryRun, Reconciliation.Report report);
}
