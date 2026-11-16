package com.opeshealth.outpatient_clinical.domain.inbox;

import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.Priority;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.TaskType;
import java.time.Instant;

/**
 * Module 6 task-creation rule (owner decision: the clinic decides which events create inbox tasks). No rule ships; the set is empty until an admin configures it.
 * {@code assigneeMode} FIXED uses {@code assignee}; SUPPLIED takes the assignee from the triggering call.
 */
public record InboxRule(String eventType, TaskType taskType, Priority priority, AssigneeMode assigneeMode, String assignee, String summaryEn, String summaryFr, boolean active,
                        String updatedBy, Instant updatedAt, long version) {
    public enum AssigneeMode { FIXED, SUPPLIED; public String db() { return name().toLowerCase(); } public static AssigneeMode fromDb(String v) { return valueOf(v.toUpperCase()); } }
}
