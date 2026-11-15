package com.opeshealth.outpatient_clinical.application.inbox;

import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface InboxRepository {
    record Page(List<InboxTask> items, String nextCursor) {}
    record Filter(String patientId, String assignedClinician, InboxTask.Status status, InboxTask.TaskType taskType) {}
    record Count(String taskType, String status, long count) {}

    void insert(String tenantId, InboxTask t);
    Optional<InboxTask> find(String tenantId, String id);
    boolean update(String tenantId, InboxTask t, long expectedVersion);
    Page page(String tenantId, Filter f, Set<String> facilityScope, String cursor, int limit);
    List<Count> counts(String tenantId, Set<String> facilityScope);
}
