package com.opeshealth.outpatient_clinical.domain;

import java.time.Instant;

/**
 * A remote (tele) consultation request (TypeScript {@code RemoteConsultRequest}). Status vocabulary exactly as TypeScript: queued, active, completed, canceled;
 * the TypeScript engine lets any status follow any other and stamps completedAt each time it is set to completed, and this port does the same (D80).
 */
public record RemoteConsult(String id, String facilityId, String patientId, String patientName, String clinicNumber, String requestingClinician, String consultantName,
                            Priority priority, Status status, String reason, String meetingUrl, Type consultationType, Integer durationMinutes, String consultationNotes,
                            String followUpId, Instant requestedAt, Instant completedAt, long version) {

    public enum Status { QUEUED, ACTIVE, COMPLETED, CANCELED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Priority { ROUTINE, URGENT, EMERGENCY;
        public String db() { return name().toLowerCase(); }
        public static Priority fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Type { VIDEO, AUDIO;
        public String db() { return name().toLowerCase(); }
        public static Type fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public RemoteConsult {
        if (patientId == null || patientId.isBlank()) throw new ClinicalValidationException("patientId is required");
        if (reason == null || reason.isBlank()) throw new ClinicalValidationException("reason is required");
        if (requestingClinician == null || requestingClinician.isBlank()) throw new ClinicalValidationException("requestingClinician is required");
        if (priority == null) throw new ClinicalValidationException("priority is required");
        if (durationMinutes != null && durationMinutes <= 0) throw new ClinicalValidationException("durationMinutes must be positive");
    }
}
