package com.opeshealth.outpatient_clinical.domain.inbox;

import java.time.Instant;
import java.util.Arrays;

/**
 * Module 6 clinician inbox task (D505). Fields and value sets are the TypeScript {@code ClinicianInboxTask} (wave2SeedData.ts) except
 * {@code patientName} (read from the patient record, not copied) and {@code assignedClinician}, which is the assignee's actor id.
 */
public record InboxTask(String id, String facilityId, String taskCode, TaskType taskType, Priority priority, String patientId, String assignedClinician,
                        String summaryEn, String summaryFr, Status status, String signedBy, Instant signedAt, String createdBy, Instant createdAt, Instant updatedAt, long version) {

    /** {@code follow_up}: worklist items created by a chat or result acknowledgement (wave 6). */
    public enum TaskType { RESULT_SIGN_OFF, RESIDENT_COSIGN, VERBAL_ORDER, SHIFT_HANDOFF, FOLLOW_UP; public String db() { return name().toLowerCase(); } public static TaskType fromDb(String v) { return parse(values(), v); } }
    public enum Priority { CRITICAL, HIGH, ROUTINE; public String db() { return name().toLowerCase(); } public static Priority fromDb(String v) { return parse(values(), v); } }
    /** {@code escalated} exists in the TypeScript type, but no TypeScript code sets it; nothing here sets it either (owner question). */
    public enum Status { PENDING, SIGNED, ESCALATED; public String db() { return name().toLowerCase(); } public static Status fromDb(String v) { return parse(values(), v); } }

    private static <E extends Enum<E>> E parse(E[] values, String v) {
        return Arrays.stream(values).filter(e -> e.name().equalsIgnoreCase(v)).findFirst().orElseThrow(() -> new IllegalArgumentException("unknown value " + v));
    }

    /** Port of TS {@code signClinicianInboxTaskRecord}: status signed, signer, time. The signer is the verified actor, passed by the service. */
    public InboxTask sign(String signer, Instant at) {
        return new InboxTask(id, facilityId, taskCode, taskType, priority, patientId, assignedClinician, summaryEn, summaryFr, Status.SIGNED, signer, at, createdBy, createdAt, at, version + 1);
    }
}
