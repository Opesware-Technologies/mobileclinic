package com.opeshealth.governance.application.docservices;

import com.opeshealth.governance.domain.docservices.DocServices.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port of the issued-document tables. Every method takes the tenant; RLS comes from the surrounding tenant transaction. */
public interface DocServicesRepository {
    record Page(List<Issued> items, String nextCursor) {}

    void insert(String tenant, Issued d);
    Optional<Issued> find(String tenant, String id, boolean forUpdate);
    Optional<Issued> findByCode(String tenant, String code);
    boolean revoke(String tenant, String id, String by, Instant at, String reason, long expectedVersion);
    Page page(String tenant, Set<String> facilities, String cursor, int limit);
    void log(String tenant, String id, String documentId, Outcome outcome, String by, Instant at);
}
