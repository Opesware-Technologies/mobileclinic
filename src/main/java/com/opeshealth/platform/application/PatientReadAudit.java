package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;

/**
 * S-09: audit of sensitive patient READS (banner, wristband scan, precautions, patient lookup, portal reads of results/invoices/documents...). Writes go to
 * the existing append-only {@code platform.sensitive_read_log} (admin view: GET /api/v1/platform/sensitive-reads) with ids only: no names, no query text,
 * no clinical content. The production adapter is asynchronous (bounded queue, batch insert, synchronous fallback when the queue is full, so nothing is
 * dropped silently); it never slows or fails the read itself.
 */
public interface PatientReadAudit {
    /**
     * @param recordKind  stable token, e.g. {@code patient_banner}, {@code wristband_scan}, {@code patient_lookup}, {@code portal_billing}
     * @param recordId    the id read (for a search: a hash of the query, never the text)
     * @param patientId   the patient concerned, or null (search)
     * @param access      {@code view} or {@code list}
     * @param purpose     short token (e.g. {@code care}, {@code self}, {@code guardian}); null when unknown
     * @param resultCount rows returned for a list/search, else null
     */
    record Read(String recordKind, String recordId, String patientId, String facilityId, String access, String purpose, Integer resultCount) {
        public static Read view(String kind, String patientId, String facilityId, String purpose) { return new Read(kind, patientId, patientId, facilityId, "view", purpose, null); }
    }

    void record(TenantContext ctx, Read read);

    PatientReadAudit NONE = (ctx, read) -> { };
}
