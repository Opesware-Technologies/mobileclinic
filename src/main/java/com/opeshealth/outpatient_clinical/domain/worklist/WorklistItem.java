package com.opeshealth.outpatient_clinical.domain.worklist;

import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.Priority;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.TaskType;
import java.time.Instant;
import java.util.Arrays;

/**
 * One per-person worklist item: a generalised {@code clinician_inbox_task} row (wave 6). Legacy inbox fields (task type, legacy status, signer) stay on the row
 * and keep working through the inbox API; {@code status} here is the worklist status (TODO|IN_PROGRESS|DONE|CANCELLED; legacy pending -> TODO, signed -> DONE).
 * Dedupe key for open items: (tenant, assignee, sourceType, sourceId).
 */
public record WorklistItem(String id, String facilityId, TaskType taskType, Priority priority, String patientId, String assignee, String summaryEn, String summaryFr,
                           Status status, SourceType sourceType, String sourceId, String sourceVersion, Origin origin, String conversationId, String chatMessageId,
                           Instant acknowledgedAt, String acknowledgedBy, Instant startedAt, String startedBy, Instant completedAt, String completedBy, String completionNote,
                           String createdBy, Instant createdAt, Instant updatedAt, long version) {

    public enum Status { TODO, IN_PROGRESS, DONE, CANCELLED; public String db() { return name().toLowerCase(); } public static Status fromDb(String v) { return parse(values(), v); }
        public boolean open() { return this == TODO || this == IN_PROGRESS; } }
    public enum SourceType { LAB_RESULT, IMAGING_RESULT, PRESCRIPTION, REFERRAL, HANDOVER_ITEM, TASK, CHAT_MESSAGE;
        public String db() { return name().toLowerCase(); } public static SourceType fromDb(String v) { return v == null ? null : parse(values(), v); } }
    public enum Origin { RESULT_LOOP, CHAT, MANUAL, RULE; public String db() { return name().toLowerCase(); } public static Origin fromDb(String v) { return parse(values(), v); } }
    public enum LinkType { CHAT_MESSAGE, RESULT_ACK, NOTE; public String db() { return name().toLowerCase(); } public static LinkType fromDb(String v) { return parse(values(), v); } }

    public record Link(String id, LinkType type, String refId, String createdBy, Instant createdAt) {}

    static <E extends Enum<E>> E parse(E[] values, String v) {
        return Arrays.stream(values).filter(e -> e.name().equalsIgnoreCase(v)).findFirst().orElseThrow(() -> new IllegalArgumentException("unknown value " + v));
    }

    public WorklistItem start(String actor, Instant at) {
        return new WorklistItem(id, facilityId, taskType, priority, patientId, assignee, summaryEn, summaryFr, Status.IN_PROGRESS, sourceType, sourceId, sourceVersion, origin,
                conversationId, chatMessageId, acknowledgedAt, acknowledgedBy, at, actor, completedAt, completedBy, completionNote, createdBy, createdAt, at, version + 1);
    }

    public WorklistItem complete(String actor, Instant at, String note) {
        return new WorklistItem(id, facilityId, taskType, priority, patientId, assignee, summaryEn, summaryFr, Status.DONE, sourceType, sourceId, sourceVersion, origin,
                conversationId, chatMessageId, acknowledgedAt, acknowledgedBy, startedAt, startedBy, at, actor, note, createdBy, createdAt, at, version + 1);
    }

    /** Reassignment hands the item over as TODO (the new assignee has not acknowledged or started it). */
    public WorklistItem reassign(String to, Instant at) {
        return new WorklistItem(id, facilityId, taskType, priority, patientId, to, summaryEn, summaryFr, Status.TODO, sourceType, sourceId, sourceVersion, origin,
                conversationId, chatMessageId, null, null, null, null, null, null, null, createdBy, createdAt, at, version + 1);
    }
}
