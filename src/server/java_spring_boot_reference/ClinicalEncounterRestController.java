package com.opeshealth.mobileclinic.controller;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Clinical Encounter REST Controller
 * Developed by Opes Health Systems
 * Spring Boot 3.x / PostgreSQL JPA Service
 */
@RestController
@RequestMapping("/api/v1/encounters")
@CrossOrigin(origins = "*")
public class ClinicalEncounterRestController {

    @Entity
    @Table(name = "clinical_encounters")
    public static class ClinicalEncounterEntity {
        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        private UUID id;

        @Column(name = "patient_id", nullable = false)
        private UUID patientId;

        @Column(name = "clinician_name", nullable = false)
        private String clinicianName;

        @Column(name = "clinician_role", nullable = false)
        private String clinicianRole;

        @Column(name = "chief_complaint", nullable = false)
        private String chiefComplaint;

        @Column(name = "examination_notes", columnDefinition = "TEXT")
        private String examinationNotes;

        @Column(name = "primary_diagnosis", nullable = false)
        private String primaryDiagnosis;

        @Column(name = "secondary_diagnosis")
        private String secondaryDiagnosis;

        @Column(name = "follow_up_required")
        private Boolean followUpRequired = false;

        @Column(name = "follow_up_date")
        private LocalDate followUpDate;

        @Column(name = "created_at")
        private LocalDateTime createdAt = LocalDateTime.now();

        // Getters & Setters
        public UUID getId() { return id; }
        public void setId(UUID id) { this.id = id; }
        public UUID getPatientId() { return patientId; }
        public void setPatientId(UUID patientId) { this.patientId = patientId; }
        public String getClinicianName() { return clinicianName; }
        public void setClinicianName(String clinicianName) { this.clinicianName = clinicianName; }
        public String getClinicianRole() { return clinicianRole; }
        public void setClinicianRole(String clinicianRole) { this.clinicianRole = clinicianRole; }
        public String getChiefComplaint() { return chiefComplaint; }
        public void setChiefComplaint(String chiefComplaint) { this.chiefComplaint = chiefComplaint; }
        public String getExaminationNotes() { return examinationNotes; }
        public void setExaminationNotes(String examinationNotes) { this.examinationNotes = examinationNotes; }
        public String getPrimaryDiagnosis() { return primaryDiagnosis; }
        public void setPrimaryDiagnosis(String primaryDiagnosis) { this.primaryDiagnosis = primaryDiagnosis; }
        public String getSecondaryDiagnosis() { return secondaryDiagnosis; }
        public void setSecondaryDiagnosis(String secondaryDiagnosis) { this.secondaryDiagnosis = secondaryDiagnosis; }
        public Boolean getFollowUpRequired() { return followUpRequired; }
        public void setFollowUpRequired(Boolean followUpRequired) { this.followUpRequired = followUpRequired; }
        public LocalDate getFollowUpDate() { return followUpDate; }
        public void setFollowUpDate(LocalDate followUpDate) { this.followUpDate = followUpDate; }
    }

    @GetMapping("/patient/{patientId}")
    public ResponseEntity<List<ClinicalEncounterEntity>> getEncountersByPatient(@PathVariable UUID patientId) {
        return ResponseEntity.ok(List.of());
    }

    @PostMapping
    public ResponseEntity<ClinicalEncounterEntity> recordEncounter(@RequestBody ClinicalEncounterEntity encounter) {
        return ResponseEntity.status(HttpStatus.CREATED).body(encounter);
    }
}
