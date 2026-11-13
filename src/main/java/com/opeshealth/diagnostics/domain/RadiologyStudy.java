package com.opeshealth.diagnostics.domain;

import java.time.Instant;

/** Radiology study (checklist 14; BR-013). TypeScript only ever moved a study from 'ordered' straight to 'completed' with findings and interpretation; that is the only transition built. */
public record RadiologyStudy(String id, String facilityId, String studyNumber, String patientId, String patientName, Type type, String bodyPart, Instant orderedAt, String orderedByActor, Status status,
                             String findings, String interpretation, String completedByActor, Instant completedAt, long version) {

    public enum Type { XRAY, ULTRASOUND, CT, MRI;
        public String db() { return name().toLowerCase(); }
        public static Type fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Status { ORDERED, PERFORMED, INTERPRETED, COMPLETED, REJECTED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public RadiologyStudy {
        if (type == null) throw new LabOrder.DiagnosticsValidationException("study type is required");
        if (bodyPart == null || bodyPart.isBlank()) throw new LabOrder.DiagnosticsValidationException("bodyPart is required");
    }

    public RadiologyStudy completed(String findingsText, String interpretationText, String actor, Instant now) {
        if (status != Status.ORDERED) throw new LabOrder.DiagnosticsValidationException("only an ordered study can be completed");
        if (findingsText == null || findingsText.isBlank() || interpretationText == null || interpretationText.isBlank()) {
            throw new LabOrder.DiagnosticsValidationException("findings and interpretation are required");
        }
        return new RadiologyStudy(id, facilityId, studyNumber, patientId, patientName, type, bodyPart, orderedAt, orderedByActor, Status.COMPLETED, findingsText.trim(), interpretationText.trim(), actor, now, version);
    }
}
