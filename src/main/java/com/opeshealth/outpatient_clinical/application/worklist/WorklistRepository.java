package com.opeshealth.outpatient_clinical.application.worklist;

import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.Priority;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface WorklistRepository {
    record Filter(Set<Status> statuses, SourceType sourceType, Priority priority, String patientId, Instant from, Instant to) {}
    record Page(List<WorklistItem> items, String nextCursor) {}

    /** Inserts unless an OPEN item already holds the dedupe key; returns whether a row was written. */
    boolean insertIfAbsent(String tenantId, WorklistItem item);
    Optional<WorklistItem> find(String tenantId, String id);
    Optional<WorklistItem> findOpen(String tenantId, String assignee, SourceType sourceType, String sourceId);
    /**
     * Records the first acknowledgement and the chat context on an existing open item (never overwrites them) and raises its priority to {@code priority} when
     * that is more urgent than the stored one (never lowers it; null keeps it).
     */
    void touch(String tenantId, String id, String acknowledgedBy, Instant at, String conversationId, String chatMessageId, Priority priority);
    /** Optimistic update of status / assignee / progress fields; false when the version moved. Throws DuplicateKeyException when the target already holds the key. */
    boolean update(String tenantId, WorklistItem item, long expectedVersion);
    Page pageMine(String tenantId, String assignee, Filter f, Set<String> facilityScope, String cursor, int limit);
    void link(String tenantId, String itemId, LinkType type, String refId, String actor, Instant at);
    List<Link> links(String tenantId, String itemId);
}
