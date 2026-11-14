package com.opeshealth.research_ctms.infrastructure;

import com.opeshealth.research_ctms.domain.ExportJobs;

/**
 * The ONLY implementation of {@link ExportJobs.ReleasePort}: it always refuses. No download link, SFTP push or partner call exists in this module; enabling release is an owner decision (recipients, transport, key
 * custody, approval) listed in docs/CLINICAL_REVIEW_TODO.md. Nothing may call a different implementation until that decision is made.
 */
public class DisabledExportRelease implements ExportJobs.ReleasePort {
    @Override
    public void release(String tenantId, String jobId, String recipient) {
        throw new ExportJobs.ReleaseDisabledException();
    }
}
