package com.opeshealth.outpatient_clinical.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;

/** A clinical encounter (TypeScript {@code ClinicalEncounter}) with what was prescribed and tested. Immutable once recorded. */
public record Encounter(String id, String facilityId, String patientId, String patientName, String clinicNumber, String preconsultId, String clinicianActorId,
                        String clinicianName, ClinicianRole clinicianRole, LocalDate date, String chiefComplaint, String examinationNotes, String primaryDiagnosis,
                        String secondaryDiagnosis, VitalSigns vitals, List<LabTest> labTests, List<PrescribedItem> prescriptions, boolean followUpRequired,
                        LocalDate followUpDate, String followUpReason, String encounterNotes, Instant createdAt) {

    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9_-]{1,120}");

    public enum ClinicianRole { DOCTOR, NURSE;
        public String db() { return name().toLowerCase(); }
        public static ClinicianRole fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record LabTest(String testName, String result, Instant conductedAt, String notes) {
        public LabTest {
            if (testName == null || testName.isBlank()) throw new ClinicalValidationException("lab test name is required");
            if (result == null) throw new ClinicalValidationException("lab test result is required");
            if (conductedAt == null) throw new ClinicalValidationException("lab test conductedAt is required");
        }
    }

    public record PrescribedItem(String medicationId, String medicationName, String dosage, String frequency, int durationDays, int quantityDispensed, String instructions) {
        public PrescribedItem {
            if (medicationId == null || !SAFE_ID.matcher(medicationId).matches()) throw new ClinicalValidationException("invalid medicationId");
            if (medicationName == null || medicationName.isBlank()) throw new ClinicalValidationException("medicationName is required");
            if (dosage == null || frequency == null || instructions == null) throw new ClinicalValidationException("dosage, frequency and instructions are required");
            if (durationDays < 0 || quantityDispensed < 0) throw new ClinicalValidationException("durationDays and quantityDispensed must be >= 0");
        }
    }

    public Encounter {
        if (chiefComplaint == null || chiefComplaint.isBlank()) throw new ClinicalValidationException("chiefComplaint is required");
        if (primaryDiagnosis == null || primaryDiagnosis.isBlank()) throw new ClinicalValidationException("primaryDiagnosis is required");
        if (examinationNotes == null) throw new ClinicalValidationException("examinationNotes is required");
        if (clinicianName == null || clinicianName.isBlank()) throw new ClinicalValidationException("clinicianName is required");
        if (clinicianRole == null) throw new ClinicalValidationException("clinicianRole is required");
        // TypeScript silently skipped the follow-up when the date was missing; that dropped an intended follow-up, so it is rejected here (D31).
        if (followUpRequired && followUpDate == null) throw new ClinicalValidationException("followUpDate is required when followUpRequired");
        vitals = vitals == null ? VitalSigns.none() : vitals;
        labTests = labTests == null ? List.of() : List.copyOf(labTests);
        prescriptions = prescriptions == null ? List.of() : List.copyOf(prescriptions);
    }
}
