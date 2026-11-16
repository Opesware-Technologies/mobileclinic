package com.opeshealth.outpatient_clinical.application.inbox;

import com.opeshealth.outpatient_clinical.domain.inbox.InboxRule;
import java.util.List;
import java.util.Optional;

/** Port of the clinic-configured task-creation rules and the per-event dedup table. Every method takes the tenant; RLS comes from the surrounding tenant transaction. */
public interface InboxRuleRepository {
    List<InboxRule> rules(String tenant);
    Optional<InboxRule> find(String tenant, String eventType, boolean forUpdate);
    void insert(String tenant, InboxRule r);
    boolean update(String tenant, InboxRule next, long expectedVersion);
    Optional<String> taskFor(String tenant, String eventType, String sourceId);
    void linkSource(String tenant, String eventType, String sourceId, String taskId);
}
