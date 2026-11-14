package com.opeshealth.hospital_operations.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Care workflow: the role worklists the clinic's paper process becomes (D370). Pure domain (no Spring, no JDBC).
 * Queues follow the owner's real flow: registration -> triage nurse -> doctor -> pharmacy / lab / imaging / admission, and the cashier sees the open bill.
 */
public final class Workflow {
    private Workflow() {}

    public static class WorkflowValidationException extends RuntimeException {
        public WorkflowValidationException(String m) { super(m); }
    }

    public enum Queue { TRIAGE, DOCTOR, PHARMACY, LAB, IMAGING, ADMISSION, CASHIER;
        public String db() { return name().toLowerCase(); }
        public static Queue fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Priority { ROUTINE, URGENT, STAT;
        public String db() { return name().toLowerCase(); }
        public static Priority fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Status { OPEN, DONE, CANCELLED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    /** Administration kinds a clinician can record (each becomes a charge line). */
    public enum AdminKind { TREATMENT, PROCEDURE, SERVICE, MEDICATION;
        public String db() { return name().toLowerCase(); }
        public static AdminKind fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record WorkItem(String id, String facilityId, Queue queue, String dedupeKey, String patientId, String patientName, String refType, String refId, String title, Priority priority,
                           Integer quantity, Map<String, String> detail, Status status, Instant createdAt, Instant updatedAt, Instant completedAt, String completedByActor, long version) {
        public WorkItem {
            if (queue == null) throw new WorkflowValidationException("queue is required");
            if (dedupeKey == null || dedupeKey.isBlank()) throw new WorkflowValidationException("dedupe key is required");
            if (patientId == null || patientId.isBlank()) throw new WorkflowValidationException("patient id is required");
            if (refId == null || refId.isBlank()) throw new WorkflowValidationException("reference id is required");
            if (title == null || title.isBlank()) throw new WorkflowValidationException("title is required");
            if (quantity != null && quantity <= 0) throw new WorkflowValidationException("quantity must be positive");
            if (priority == null) priority = Priority.ROUTINE;
            if (status == null) status = Status.OPEN;
            if (patientName == null) patientName = "";
            detail = detail == null ? Map.of() : Map.copyOf(detail);
        }

        public WorkItem completed(Instant at, String actor) {
            if (status != Status.OPEN) throw new WorkflowValidationException("the item is " + status.db() + " and cannot be completed");
            return new WorkItem(id, facilityId, queue, dedupeKey, patientId, patientName, refType, refId, title, priority, quantity, detail, Status.DONE, createdAt, at, at, actor, version);
        }
    }

    /** Stay of one admission as the nightly bed-day job sees it. {@code nextNight} = first night not yet charged. */
    public record Stay(String admissionId, String facilityId, String patientId, String wardCategory, LocalDate admitDate, LocalDate dischargeDate, LocalDate nextNight) {}

    /**
     * Bed-day rule (D374). The TypeScript billed bed days only by hand at discharge: {@code days = max(1, entered number)} (InpatientWardManager.tsx, handleDischarge) at hard-coded rates (not ported).
     * Ported part: a stay that ends the day it began still counts one day (minimum 1). Placeholder part (listed in CLINICAL_REVIEW_TODO): a bed-day is a NIGHT slept, charged once the night has
     * passed: nights are the calendar dates D with admitDate <= D < end, where end = today for a patient still admitted, and max(dischargeDate, admitDate + 1) once discharged.
     * Returns the uncharged nights (from {@code nextNight}), oldest first, at most {@code max}.
     */
    public static List<LocalDate> nightsDue(LocalDate admitDate, LocalDate dischargeDate, LocalDate nextNight, LocalDate today, int max) {
        LocalDate end = dischargeDate == null ? today : (dischargeDate.isAfter(admitDate) ? dischargeDate : admitDate.plusDays(1));
        List<LocalDate> out = new ArrayList<>();
        LocalDate d = nextNight.isBefore(admitDate) ? admitDate : nextNight;
        while (d.isBefore(end) && out.size() < max) { out.add(d); d = d.plusDays(1); }
        return out;
    }
}
