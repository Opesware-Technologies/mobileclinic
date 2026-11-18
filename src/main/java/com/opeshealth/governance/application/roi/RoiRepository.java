package com.opeshealth.governance.application.roi;

import com.opeshealth.governance.domain.roi.Roi.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port of the release-of-information tables. Every method takes the tenant; RLS comes from the surrounding tenant transaction. */
public interface RoiRepository {
    record Page(List<Request> items, String nextCursor) {}

    void insert(String tenant, Request r);
    Optional<Request> find(String tenant, String id, boolean forUpdate);
    boolean update(String tenant, Request next, long expectedVersion);
    Page page(String tenant, Status status, Set<String> facilities, String cursor, int limit);
    void insertRedaction(String tenant, Redaction r);
    List<Redaction> redactions(String tenant, String requestId);
    void insertDisclosure(String tenant, Disclosure d);
    /** Disclosures of one patient with disclosed_at in [from, to), newest first, facility-scoped. */
    List<Disclosure> disclosures(String tenant, String patientId, Instant from, Instant to, Set<String> facilities, int limit);
}
