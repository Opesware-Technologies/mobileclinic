package com.opeshealth.outpatient_clinical.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** A follow-up to chase (TypeScript {@code FollowUpRecord}). Status may move between any two values, as in the TypeScript app. */
public record FollowUp(String id, String facilityId, String patientId, String patientName, String patientPhone, String encounterId, Origin origin, LocalDate dueDate,
                       String reason, String assignedStaff, Status status, Instant lastContactedAt, List<Note> notes, long version) {

    public enum Status { PENDING, CONTACTED, RESOLVED, REQUIRES_VISIT;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Origin { ENCOUNTER, BULK, CARE_PLAN;
        public String db() { return name().toLowerCase(); }
        public static Origin fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Note(String text, String notedBy, Instant notedAt) {}

    public FollowUp {
        if (reason == null || reason.isBlank()) throw new ClinicalValidationException("reason is required");
        if (dueDate == null) throw new ClinicalValidationException("dueDate is required");
        notes = notes == null ? List.of() : List.copyOf(notes);
    }
}
