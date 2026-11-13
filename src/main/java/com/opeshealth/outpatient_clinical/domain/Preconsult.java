package com.opeshealth.outpatient_clinical.domain;

import java.time.Instant;
import java.util.List;

/** A triage visit waiting for consultation (TypeScript {@code PreconsultRecord}). Acuity is computed by {@link TriageScoring}, never supplied. */
public record Preconsult(String id, String facilityId, String patientId, String patientName, String clinicNumber, String reasonForVisit, List<String> symptoms,
                         String symptomNotes, int durationValue, DurationUnit durationUnit, boolean tookPriorMedication, String priorMedicationDetails, int painScore,
                         TriageScoring.Acuity acuity, Status status, String createdBy, Instant createdAt, long version) {

    public enum DurationUnit { HOURS, DAYS, WEEKS, MONTHS;
        public String db() { return name().toLowerCase(); }
        public static DurationUnit fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Status { WAITING, COMPLETED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public Preconsult {
        if (reasonForVisit == null || reasonForVisit.isBlank()) throw new ClinicalValidationException("reasonForVisit is required");
        if (durationValue < 0) throw new ClinicalValidationException("durationValue must be >= 0");
        if (durationUnit == null) throw new ClinicalValidationException("durationUnit is required");
        if (painScore < 0 || painScore > 10) throw new ClinicalValidationException("painScore must be between 0 and 10");
        symptoms = symptoms == null ? List.of() : List.copyOf(symptoms);
        for (String s : symptoms) if (s == null || s.isBlank()) throw new ClinicalValidationException("symptoms must not be blank");
    }
}
